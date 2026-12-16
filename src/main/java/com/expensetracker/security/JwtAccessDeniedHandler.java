package com.expensetracker.security;

import java.io.IOException;

import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import com.expensetracker.dto.response.ErrorResponse;
import com.expensetracker.util.SecurityErrorWriter;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class JwtAccessDeniedHandler implements AccessDeniedHandler {

	private final SecurityErrorWriter securityErrorWriter;

	public JwtAccessDeniedHandler(SecurityErrorWriter securityErrorWriter) {
		this.securityErrorWriter = securityErrorWriter;
	}

	@Override
	public void handle(
			HttpServletRequest request,
			HttpServletResponse response,
			AccessDeniedException accessDeniedException) throws IOException {
		if (response.isCommitted()) {
			return;
		}
		response.setStatus(HttpServletResponse.SC_FORBIDDEN);
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		securityErrorWriter.write(
				response,
				ErrorResponse.of(
						HttpServletResponse.SC_FORBIDDEN,
						"Forbidden",
						"Access is denied",
						request.getRequestURI()));
	}

}