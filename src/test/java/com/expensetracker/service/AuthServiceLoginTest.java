package com.expensetracker.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.expensetracker.config.JwtProperties;
import com.expensetracker.dto.request.LoginRequest;
import com.expensetracker.dto.response.AuthResponse;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.security.JwtService;

@ExtendWith(MockitoExtension.class)
class AuthServiceLoginTest {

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

	@Mock
	private Authentication authentication;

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
	void login_returnsBearerTokenAfterSuccessfulAuthentication() {
		LoginRequest request = new LoginRequest("User@Example.com", RAW_PASSWORD);
		when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
				.thenReturn(authentication);
		when(authentication.getName()).thenReturn("user@example.com");
		when(jwtService.generateToken("user@example.com")).thenReturn("jwt-token");
		when(jwtProperties.getExpirationSeconds()).thenReturn(3600L);

		AuthResponse response = authService.login(request);

		assertThat(response.accessToken()).isEqualTo("jwt-token");
		assertThat(response.tokenType()).isEqualTo("Bearer");
		assertThat(response.expiresIn()).isEqualTo(3600L);
		verify(jwtService).generateToken("user@example.com");
	}

	@Test
	void login_rejectsIncorrectPassword() {
		LoginRequest request = new LoginRequest("user@example.com", "wrong");
		when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
				.thenThrow(new BadCredentialsException("bad"));

		assertThatThrownBy(() -> authService.login(request))
				.isInstanceOf(BadCredentialsException.class)
				.hasMessage("Invalid email or password");

		verify(jwtService, never()).generateToken(any());
	}

	@Test
	void login_rejectsUnknownEmail() {
		LoginRequest request = new LoginRequest("missing@example.com", RAW_PASSWORD);
		when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
				.thenThrow(new BadCredentialsException("bad"));

		assertThatThrownBy(() -> authService.login(request))
				.isInstanceOf(BadCredentialsException.class)
				.hasMessage("Invalid email or password");
	}

	@Test
	void login_normalizesEmailBeforeAuthentication() {
		LoginRequest request = new LoginRequest("MixedCase@Example.COM", RAW_PASSWORD);
		when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
				.thenAnswer(invocation -> {
					UsernamePasswordAuthenticationToken token = invocation.getArgument(0);
					assertThat(token.getPrincipal()).isEqualTo("mixedcase@example.com");
					assertThat(token.getCredentials()).isEqualTo(RAW_PASSWORD);
					return authentication;
				});
		when(authentication.getName()).thenReturn("mixedcase@example.com");
		when(jwtService.generateToken("mixedcase@example.com")).thenReturn("token");
		when(jwtProperties.getExpirationSeconds()).thenReturn(3600L);

		authService.login(request);
	}

}