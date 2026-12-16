package com.expensetracker.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.expensetracker.dto.request.LoginRequest;
import com.expensetracker.dto.request.RegisterRequest;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

class AuthRequestValidationTest {

	private static Validator validator;

	@BeforeAll
	static void setUpValidator() {
		ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
		validator = factory.getValidator();
	}

	@Test
	void registerPassword_rejectsShortPassword() {
		RegisterRequest request = new RegisterRequest("Alice", "alice@example.com", "short1");

		Set<ConstraintViolation<RegisterRequest>> violations = validator.validate(request);

		assertThat(violations).anyMatch(v -> "password".equals(v.getPropertyPath().toString()));
	}

	@Test
	void registerPassword_rejectsPasswordExceeding72Utf8Bytes() {
		String password = "😀".repeat(19);
		RegisterRequest request = new RegisterRequest("Alice", "alice@example.com", password);

		Set<ConstraintViolation<RegisterRequest>> violations = validator.validate(request);

		assertThat(password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isGreaterThan(72);
		assertThat(violations).anyMatch(v -> "password".equals(v.getPropertyPath().toString()));
	}

	@Test
	void registerPassword_acceptsBoundaryUnicodePasswordWithinByteLimit() {
		String password = "Aa1!" + "😀".repeat(17);
		assertThat(password.length()).isGreaterThanOrEqualTo(8);
		assertThat(password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isLessThanOrEqualTo(72);

		RegisterRequest request = new RegisterRequest("Alice", "alice@example.com", password);

		assertThat(validator.validate(request)).isEmpty();
	}

	@Test
	void loginPassword_rejectsWhitespaceOnlyPassword() {
		LoginRequest request = new LoginRequest("user@example.com", "   ");

		Set<ConstraintViolation<LoginRequest>> violations = validator.validate(request);

		assertThat(violations).anyMatch(v -> "password".equals(v.getPropertyPath().toString()));
	}

	@Test
	void loginPassword_allowsShortPasswordWithoutRegistrationMinimum() {
		LoginRequest request = new LoginRequest("user@example.com", "abc");

		assertThat(validator.validate(request)).isEmpty();
	}

	@Test
	void loginPassword_rejectsPasswordExceeding72Utf8Bytes() {
		String password = "x".repeat(73);
		LoginRequest request = new LoginRequest("user@example.com", password);

		Set<ConstraintViolation<LoginRequest>> violations = validator.validate(request);

		assertThat(violations).anyMatch(v -> "password".equals(v.getPropertyPath().toString()));
	}

	@Test
	void loginPassword_acceptsMultibytePasswordAtByteBoundary() {
		String password = "😀".repeat(18);
		assertThat(password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isLessThanOrEqualTo(72);

		LoginRequest request = new LoginRequest("user@example.com", password);

		assertThat(validator.validate(request)).isEmpty();
	}

	@Test
	void registerRequest_reportsFieldPathsForInvalidInput() {
		RegisterRequest request = new RegisterRequest("", "not-an-email", "   ");

		Set<String> fields = validator.validate(request).stream()
				.map(v -> v.getPropertyPath().toString())
				.collect(Collectors.toSet());

		assertThat(fields).contains("name", "email", "password");
	}

}