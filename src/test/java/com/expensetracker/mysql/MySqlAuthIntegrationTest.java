package com.expensetracker.mysql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

import com.expensetracker.dto.request.LoginRequest;
import com.expensetracker.dto.request.RegisterRequest;
import com.expensetracker.dto.response.AuthResponse;
import com.expensetracker.dto.response.UserResponse;
import com.expensetracker.entity.Category;
import com.expensetracker.entity.Role;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;
import com.expensetracker.exception.DuplicateEmailConstraintDetector;
import com.expensetracker.exception.DuplicateEmailException;
import com.expensetracker.repository.CategoryRepository;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.security.JwtService;
import com.expensetracker.service.AuthService;

import javax.sql.DataSource;

@SpringBootTest
@ActiveProfiles("mysql-it")
@ContextConfiguration(initializers = MySqlIntegrationSafetyInitializer.class)
@EnabledIfEnvironmentVariable(named = "MYSQL_IT", matches = "true")
class MySqlAuthIntegrationTest {

	private static final String PASSWORD = "Password1!";

	@Autowired
	private AuthService authService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private JwtService jwtService;

	@Autowired
	private DataSource dataSource;

	private String email;

	@AfterEach
	void deleteCreatedUser() {
		if (email != null) {
			userRepository.findByEmail(email).ifPresent(user -> {
				categoryRepository.deleteAll(categoryRepository.findByUserId(user.getId()));
				userRepository.delete(user);
			});
		}
	}

	@Test
	void usesApprovedMySqlDatabase() throws SQLException {
		try (Connection connection = dataSource.getConnection()) {
			String product = connection.getMetaData().getDatabaseProductName();
			String database = connection.getCatalog();
			assertThat(product).containsIgnoringCase("MySQL");
			assertThat(database).isEqualTo(MySqlIntegrationSafetyInitializer.APPROVED_DATABASE);
			assertThat(connection.getMetaData().getURL())
					.startsWith(MySqlIntegrationSafetyInitializer.APPROVED_URL);
		}
	}

	@Test
	void registrationPersistsNormalizedEmailBcryptHashAndUserRole() {
		email = uniqueEmail();
		UserResponse response = authService.register(new RegisterRequest("MySQL User", email.toUpperCase(), PASSWORD));
		User stored = userRepository.findByEmail(email).orElseThrow();

		assertThat(response.email()).isEqualTo(email);
		assertThat(response.role()).isEqualTo(Role.USER);
		assertThat(stored.getEmail()).isEqualTo(email);
		assertThat(stored.getRole()).isEqualTo(Role.USER);
		assertThat(stored.getPassword()).isNotEqualTo(PASSWORD);
		assertThat(stored.getPassword()).startsWith("$2");
		assertThat(passwordEncoder.matches(PASSWORD, stored.getPassword())).isTrue();
	}

	@Test
	void duplicateAndCaseInsensitiveRegistrationAreRejected() {
		email = uniqueEmail();
		authService.register(new RegisterRequest("First", email, PASSWORD));

		assertThatThrownBy(() -> authService.register(new RegisterRequest("Second", email, PASSWORD)))
				.isInstanceOf(DuplicateEmailException.class);
		assertThatThrownBy(() -> authService.register(new RegisterRequest("Third", email.toUpperCase(), PASSWORD)))
				.isInstanceOf(DuplicateEmailException.class);
		assertThat(userRepository.findByEmail(email)).isPresent();
	}

	@Test
	void mysqlUniqueEmailViolationIsDetectedAndUnrelatedViolationIsNot() {
		email = uniqueEmail();
		userRepository.saveAndFlush(new User("Direct", email, passwordEncoder.encode(PASSWORD)));
		User owner = userRepository.findByEmail(email).orElseThrow();
		categoryRepository.saveAndFlush(new Category("Food", TransactionType.EXPENSE, owner));

		Throwable duplicate = catchThrowable(() -> userRepository.saveAndFlush(
				new User("Again", email, passwordEncoder.encode(PASSWORD))));
		assertThat(duplicate).isInstanceOf(DataIntegrityViolationException.class);
		assertThat(DuplicateEmailConstraintDetector.isDuplicateEmailViolation(
				(DataIntegrityViolationException) duplicate)).isTrue();

		Throwable unrelated = catchThrowable(() -> categoryRepository.saveAndFlush(
				new Category("Food", TransactionType.EXPENSE, owner)));
		assertThat(unrelated).isInstanceOf(DataIntegrityViolationException.class);
		assertThat(DuplicateEmailConstraintDetector.isDuplicateEmailViolation(
				(DataIntegrityViolationException) unrelated)).isFalse();
	}

	@Test
	void loginUsesPersistedMysqlUserAndRejectsBadCredentials() {
		email = uniqueEmail();
		authService.register(new RegisterRequest("Login", email, PASSWORD));

		AuthResponse response = authService.login(new LoginRequest(email.toUpperCase(), PASSWORD));
		assertThat(response.tokenType()).isEqualTo("Bearer");
		assertThat(response.expiresIn()).isPositive();
		assertThat(jwtService.validateTokenAndExtractSubject(response.accessToken())).isEqualTo(email);

		assertThatThrownBy(() -> authService.login(new LoginRequest(email, "WrongPass1!")))
				.isInstanceOf(BadCredentialsException.class)
				.hasMessage("Invalid email or password");
		assertThatThrownBy(() -> authService.login(new LoginRequest(uniqueEmail(), PASSWORD)))
				.isInstanceOf(BadCredentialsException.class)
				.hasMessage("Invalid email or password");
	}

	@Test
	void concurrentRegistrationPersistsExactlyOneUser() throws Exception {
		email = uniqueEmail();
		CyclicBarrier start = new CyclicBarrier(2);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		AtomicInteger successes = new AtomicInteger();
		AtomicInteger duplicates = new AtomicInteger();
		AtomicReference<Throwable> unexpected = new AtomicReference<>();

		try {
			Future<?> first = submit(executor, start, successes, duplicates, unexpected);
			Future<?> second = submit(executor, start, successes, duplicates, unexpected);
			first.get(15, TimeUnit.SECONDS);
			second.get(15, TimeUnit.SECONDS);
		}
		finally {
			executor.shutdownNow();
		}

		assertThat(unexpected.get()).isNull();
		assertThat(successes.get()).isEqualTo(1);
		assertThat(duplicates.get()).isEqualTo(1);
		assertThat(userRepository.findByEmail(email)).isPresent();
	}

	private Future<?> submit(
			ExecutorService executor,
			CyclicBarrier start,
			AtomicInteger successes,
			AtomicInteger duplicates,
			AtomicReference<Throwable> unexpected) {
		return executor.submit(() -> {
			try {
				start.await(5, TimeUnit.SECONDS);
				authService.register(new RegisterRequest("Race", email, PASSWORD));
				successes.incrementAndGet();
			}
			catch (DuplicateEmailException exception) {
				duplicates.incrementAndGet();
			}
			catch (Throwable exception) {
				unexpected.compareAndSet(null, exception);
			}
			return null;
		});
	}

	private static String uniqueEmail() {
		return "mysql-it-" + UUID.randomUUID() + "@example.com";
	}

}
