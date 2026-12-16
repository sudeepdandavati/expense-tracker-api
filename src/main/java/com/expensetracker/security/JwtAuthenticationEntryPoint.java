package com.expensetracker.security;

import java.io.IOException;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import com.expensetracker.dto.response.ErrorResponse;
import com.expensetracker.util.SecurityErrorWriter;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class JwtAuthenticationEntryPoint implements AuthenticationEntryPoint {

	private final SecurityErrorWriter securityErrorWriter;

	public JwtAuthenticationEntryPoint(SecurityErrorWriter securityErrorWriter) {
		this.securityErrorWriter = securityErrorWriter;
	}

	@Override
	public void commence(
			HttpServletRequest request,
			HttpServletResponse response,
			AuthenticationException authException) throws IOException {
		if (response.isCommitted()) {
			return;
		}
		response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
		response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		securityErrorWriter.write(
				response,
				ErrorResponse.of(
						HttpServletResponse.SC_UNAUTHORIZED,
						"Unauthorized",
						"Authentication is required",
						request.getRequestURI()));
	}

}