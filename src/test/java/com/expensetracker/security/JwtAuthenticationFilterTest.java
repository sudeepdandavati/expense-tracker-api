package com.expensetracker.security;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;

import jakarta.servlet.FilterChain;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

	@Mock
	private JwtService jwtService;

	@Mock
	private CustomUserDetailsService userDetailsService;

	@Mock
	private AuthenticationEntryPoint authenticationEntryPoint;

	@Mock
	private FilterChain filterChain;

	@AfterEach
	void clearSecurityContext() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void databaseFailureIsNotTreatedAsInvalidJwt() {
		JwtAuthenticationFilter filter = new JwtAuthenticationFilter(
				jwtService, userDetailsService, authenticationEntryPoint);
		when(jwtService.validateTokenAndExtractSubject("signed-token")).thenReturn("user@example.com");
		when(userDetailsService.loadUserByUsername("user@example.com"))
				.thenThrow(new DataAccessResourceFailureException("database unavailable"));

		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/me");
		request.addHeader("Authorization", "Bearer signed-token");

		assertThatThrownBy(() -> filter.doFilter(request, new MockHttpServletResponse(), filterChain))
				.isInstanceOf(DataAccessResourceFailureException.class);
	}

}