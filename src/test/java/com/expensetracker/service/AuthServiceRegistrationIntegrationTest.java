package com.expensetracker.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.expensetracker.dto.request.RegisterRequest;
import com.expensetracker.dto.response.UserResponse;
import com.expensetracker.entity.Role;
import com.expensetracker.exception.DuplicateEmailException;
import com.expensetracker.repository.UserRepository;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AuthServiceRegistrationIntegrationTest {

	private static final String RAW_PASSWORD = "Password1!";

	@Autowired
	private AuthService authService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Test
	void register_persistsBcryptHashAndMatchesOriginalPassword() {
		UserResponse response = authService.register(
				new RegisterRequest("Integration User", "integration@example.com", RAW_PASSWORD));

		var persisted = userRepository.findByEmail("integration@example.com").orElseThrow();
		assertThat(response.email()).isEqualTo("integration@example.com");
		assertThat(response.role()).isEqualTo(Role.USER);
		assertThat(persisted.getPassword()).startsWith("$2a$");
		assertThat(persisted.getPassword()).isNotEqualTo(RAW_PASSWORD);
		assertThat(passwordEncoder.matches(RAW_PASSWORD, persisted.getPassword())).isTrue();
	}

	@Test
	void register_rejectsDuplicateEmailUsingDatabaseConstraint() {
		authService.register(new RegisterRequest("First", "dup-db@example.com", RAW_PASSWORD));

		assertThatThrownBy(() -> authService.register(
				new RegisterRequest("Second", "DUP-DB@example.com", "AnotherPass1!")))
				.isInstanceOf(DuplicateEmailException.class);
	}

	@Test
	void register_normalizesEmailBeforePersistence() {
		authService.register(new RegisterRequest("Norm", "MixedCase@Example.COM", RAW_PASSWORD));

		assertThat(userRepository.existsByEmail("mixedcase@example.com")).isTrue();
		assertThat(userRepository.findByEmail("mixedcase@example.com")).isPresent();
	}

}