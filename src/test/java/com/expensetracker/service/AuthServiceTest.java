package com.expensetracker.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.expensetracker.config.JwtProperties;
import com.expensetracker.dto.request.RegisterRequest;
import com.expensetracker.security.JwtService;
import com.expensetracker.dto.response.UserResponse;
import com.expensetracker.entity.Role;
import com.expensetracker.entity.User;
import com.expensetracker.exception.DuplicateEmailException;
import com.expensetracker.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

	private static final String RAW_PASSWORD = "Password1!";

	@Mock
	private UserRepository userRepository;

	@Mock
	private PasswordEncoder passwordEncoder;

	@Mock
	private AuthenticationManager authenticationManager;

	@Mock
	private JwtService jwtService;

	@Mock
	private JwtProperties jwtProperties;

	private AuthService authService;

	@BeforeEach
	void setUp() {
		authService = new AuthService(
				userRepository,
				passwordEncoder,
				authenticationManager,
				jwtService,
				jwtProperties);
	}

	@Test
	void register_successfullyPersistsHashedUserAndReturnsSafeResponse() {
		RegisterRequest request = new RegisterRequest("Alice", "  Alice@Example.com ", RAW_PASSWORD);
		when(userRepository.existsByEmail("alice@example.com")).thenReturn(false);
		when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn("$2a$10$hashed-password");
		when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
			User user = invocation.getArgument(0);
			user.setId(1L);
			return user;
		});

		UserResponse response = authService.register(request);

		ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
		verify(userRepository).saveAndFlush(userCaptor.capture());
		User persisted = userCaptor.getValue();

		assertThat(persisted.getEmail()).isEqualTo("alice@example.com");
		assertThat(persisted.getRole()).isEqualTo(Role.USER);
		assertThat(persisted.getPassword()).isEqualTo("$2a$10$hashed-password");
		assertThat(persisted.getPassword()).isNotEqualTo(RAW_PASSWORD);

		assertThat(response.id()).isEqualTo(1L);
		assertThat(response.email()).isEqualTo("alice@example.com");
		assertThat(response.role()).isEqualTo(Role.USER);
		assertThat(response.name()).isEqualTo("Alice");
	}

	@Test
	void register_rejectsDuplicateEmailBeforeSave() {
		RegisterRequest request = new RegisterRequest("Alice", "dup@example.com", RAW_PASSWORD);
		when(userRepository.existsByEmail("dup@example.com")).thenReturn(true);

		assertThatThrownBy(() -> authService.register(request))
				.isInstanceOf(DuplicateEmailException.class);

		verify(userRepository, never()).saveAndFlush(any());
	}

	@Test
	void register_rejectsCaseInsensitiveDuplicateEmailBeforeSave() {
		RegisterRequest request = new RegisterRequest("Bob", "NEW@EXAMPLE.COM", RAW_PASSWORD);
		when(userRepository.existsByEmail("new@example.com")).thenReturn(true);

		assertThatThrownBy(() -> authService.register(request))
				.isInstanceOf(DuplicateEmailException.class);
	}

	@Test
	void register_mapsConfirmedUniqueConstraintViolationToDuplicateEmailException() {
		RegisterRequest request = new RegisterRequest("Alice", "race@example.com", RAW_PASSWORD);
		when(userRepository.existsByEmail("race@example.com")).thenReturn(false);
		when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn("$2a$10$hashed-password");
		when(userRepository.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException(
				"Unique index or primary key violation: PUBLIC.UK_USERS_EMAIL_INDEX_4 ON PUBLIC.USERS(EMAIL)"));

		assertThatThrownBy(() -> authService.register(request))
				.isInstanceOf(DuplicateEmailException.class);
	}

	@Test
	void register_rethrowsUnrelatedDataIntegrityViolation() {
		RegisterRequest request = new RegisterRequest("Alice", "alice@example.com", RAW_PASSWORD);
		when(userRepository.existsByEmail("alice@example.com")).thenReturn(false);
		when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn("$2a$10$hashed-password");
		DataIntegrityViolationException unrelated = new DataIntegrityViolationException("foreign key failure");
		when(userRepository.saveAndFlush(any(User.class))).thenThrow(unrelated);

		assertThatThrownBy(() -> authService.register(request)).isSameAs(unrelated);
	}

	@Test
	void register_assignsUserRoleExplicitly() {
		RegisterRequest request = new RegisterRequest("Carol", "carol@example.com", RAW_PASSWORD);
		when(userRepository.existsByEmail("carol@example.com")).thenReturn(false);
		when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn("$2a$10$hash");
		when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		authService.register(request);

		ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
		verify(userRepository).saveAndFlush(userCaptor.capture());
		assertThat(userCaptor.getValue().getRole()).isEqualTo(Role.USER);
	}

}