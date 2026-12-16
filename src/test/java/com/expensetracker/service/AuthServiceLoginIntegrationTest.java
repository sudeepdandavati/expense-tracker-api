package com.expensetracker.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.expensetracker.dto.request.LoginRequest;
import com.expensetracker.dto.request.RegisterRequest;
import com.expensetracker.dto.response.AuthResponse;
import com.expensetracker.security.JwtService;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AuthServiceLoginIntegrationTest {

	private static final String RAW_PASSWORD = "Password1!";

	@Autowired
	private AuthService authService;

	@Autowired
	private JwtService jwtService;

	@Test
	void login_authenticatesRegisteredUserAndReturnsValidJwt() {
		authService.register(new RegisterRequest("Login User", "login-user@example.com", RAW_PASSWORD));

		AuthResponse response = authService.login(new LoginRequest("Login-User@Example.COM", RAW_PASSWORD));

		assertThat(response.accessToken()).isNotBlank();
		assertThat(response.tokenType()).isEqualTo("Bearer");
		assertThat(response.expiresIn()).isEqualTo(3600L);
		assertThat(response.accessToken()).doesNotContain(RAW_PASSWORD);
		assertThat(jwtService.validateTokenAndExtractSubject(response.accessToken()))
				.isEqualTo("login-user@example.com");
	}

	@Test
	void login_rejectsIncorrectPasswordForRegisteredUser() {
		authService.register(new RegisterRequest("Wrong Password", "wrong-pass@example.com", RAW_PASSWORD));

		assertThatThrownBy(() -> authService.login(new LoginRequest("wrong-pass@example.com", "WrongPass2!")))
				.isInstanceOf(BadCredentialsException.class)
				.hasMessage("Invalid email or password");
	}

	@Test
	void login_rejectsUnknownEmail() {
		assertThatThrownBy(() -> authService.login(new LoginRequest("ghost@example.com", RAW_PASSWORD)))
				.isInstanceOf(BadCredentialsException.class)
				.hasMessage("Invalid email or password");
	}

}