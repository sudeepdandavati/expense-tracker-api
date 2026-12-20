package com.expensetracker.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.validation.method.MethodValidationResult;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.expensetracker.dto.response.ErrorResponse;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class CategoryExceptionHandlerTest {

	private static final String SECRET_SQL = "insert into categories values ('jdbc:mysql://root:secret@localhost/db')";

	private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	private MockHttpServletRequest request;

	@BeforeEach
	void setUp() {
		request = new MockHttpServletRequest();
		request.setRequestURI("/api/categories/15");
	}

	@Test
	void categoryNotFoundMapsTo404() throws Exception {
		ErrorResponse body = assertBusinessError(handler.handleCategoryNotFound(new CategoryNotFoundException(), request),
				HttpStatus.NOT_FOUND, "Not Found", CategoryNotFoundException.MESSAGE);
		assertSafeBody(body, SECRET_SQL);
	}

	@Test
	void duplicateCategoryMapsTo409WithoutSqlDetails() throws Exception {
		DuplicateCategoryException exception = new DuplicateCategoryException(
				new IllegalStateException(SECRET_SQL + " uk_categories_user_name_type"));

		ErrorResponse body = assertBusinessError(handler.handleDuplicateCategory(exception, request),
				HttpStatus.CONFLICT, "Conflict", DuplicateCategoryException.MESSAGE);
		assertSafeBody(body, "jdbc:mysql");
		assertSafeBody(body, "uk_categories_user_name_type");
	}

	@Test
	void categoryInUseDeleteAndTypeChangeMapTo409() throws Exception {
		assertBusinessError(handler.handleCategoryInUse(
				CategoryInUseException.of(CategoryInUseException.Reason.DELETE), request),
				HttpStatus.CONFLICT, "Conflict", CategoryInUseException.DELETE_MESSAGE);
		ErrorResponse typeChange = assertBusinessError(handler.handleCategoryInUse(
				CategoryInUseException.of(CategoryInUseException.Reason.TYPE_CHANGE,
						new IllegalStateException("transaction 4")), request),
				HttpStatus.CONFLICT, "Conflict", CategoryInUseException.TYPE_CHANGE_MESSAGE);
		assertSafeBody(typeChange, "transaction 4");
	}

	@Test
	void invalidPathParameterMapsTo400WithoutEchoingTheValue() throws Exception {
		MethodArgumentTypeMismatchException exception = new MethodArgumentTypeMismatchException(
				"not-a-long", Long.class, "id", null, new NumberFormatException("not-a-long"));

		ResponseEntity<ErrorResponse> response = handler.handleTypeMismatch(exception, request);
		ErrorResponse body = response.getBody();

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
		assertThat(body.status()).isEqualTo(400);
		assertThat(body.error()).isEqualTo("Bad Request");
		assertThat(body.message()).isEqualTo("Invalid request parameter");
		assertThat(body.path()).isEqualTo("/api/categories/15");
		assertThat(body.fieldErrors()).isEmpty();
		assertSafeBody(body, "not-a-long");
	}

	@Test
	void requestMethodValidationMapsTo400AndReturnValueValidationMapsTo500() throws Exception {
		MethodValidationResult requestFailure = mock(MethodValidationResult.class);
		when(requestFailure.isForReturnValue()).thenReturn(false);
		when(requestFailure.getParameterValidationResults()).thenReturn(List.of());
		when(requestFailure.getCrossParameterValidationResults()).thenReturn(List.of());

		ErrorResponse requestBody = handler.handleMethodValidation(
				new HandlerMethodValidationException(requestFailure), request).getBody();
		assertThat(requestBody.status()).isEqualTo(400);
		assertThat(requestBody.message()).isEqualTo("Invalid request parameter");
		assertSafeBody(requestBody, "not-a-long");

		MethodValidationResult returnFailure = mock(MethodValidationResult.class);
		when(returnFailure.isForReturnValue()).thenReturn(true);
		when(returnFailure.getParameterValidationResults()).thenReturn(List.of());
		when(returnFailure.getCrossParameterValidationResults()).thenReturn(List.of());

		ErrorResponse returnBody = handler.handleMethodValidation(
				new HandlerMethodValidationException(returnFailure), request).getBody();
		assertThat(returnBody.status()).isEqualTo(500);
		assertThat(returnBody.message()).isEqualTo("An unexpected error occurred");
		assertSafeBody(returnBody, "secret-return");
	}

	@Test
	void unexpectedDatabaseExceptionStaysGeneric() throws Exception {
		DataIntegrityViolationException exception = new DataIntegrityViolationException(SECRET_SQL);

		ResponseEntity<ErrorResponse> response = handler.handleUnexpected(exception, request);
		ErrorResponse body = response.getBody();

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
		assertThat(body.status()).isEqualTo(500);
		assertThat(body.message()).isEqualTo("An unexpected error occurred");
		assertThat(body.fieldErrors()).isEmpty();
		assertSafeBody(body, "jdbc:mysql");
		assertSafeBody(body, "secret");
	}

	@Test
	void duplicateEmailAndBadCredentialsBehaviorIsUnchanged() {
		ResponseEntity<ErrorResponse> duplicateEmail = handler.handleDuplicateEmail(
				new DuplicateEmailException("Email is already registered"), request);
		ResponseEntity<ErrorResponse> badCredentials = handler.handleBadCredentials(
				new BadCredentialsException("Invalid email or password"), request);

		assertThat(duplicateEmail.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
		assertThat(duplicateEmail.getBody().message()).isEqualTo("Email is already registered");
		assertThat(duplicateEmail.getBody().fieldErrors()).isEmpty();
		assertThat(badCredentials.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
		assertThat(badCredentials.getBody().error()).isEqualTo("Unauthorized");
		assertThat(badCredentials.getBody().message()).isEqualTo("Invalid email or password");
		assertThat(badCredentials.getBody().fieldErrors()).isEmpty();
	}

	@Test
	void missingAuthenticatedUserMapsTo401WithoutIdentityDetails() throws Exception {
		UsernameNotFoundException exception = new UsernameNotFoundException("User not found owner@example.com");

		ResponseEntity<ErrorResponse> response = handler.handleMissingAuthenticatedUser(exception, request);
		ErrorResponse body = response.getBody();

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
		assertThat(response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE)).contains("Bearer");
		assertThat(body.status()).isEqualTo(401);
		assertThat(body.error()).isEqualTo("Unauthorized");
		assertThat(body.message()).isEqualTo("Authentication is required");
		assertThat(body.path()).isEqualTo("/api/categories/15");
		assertThat(body.fieldErrors()).isEmpty();
		assertSafeBody(body, "owner@example.com");
		assertSafeBody(body, "User not found");
	}

	private ErrorResponse assertBusinessError(ResponseEntity<ErrorResponse> response, HttpStatus status, String error,
			String message) {
		ErrorResponse body = response.getBody();
		assertThat(response.getStatusCode()).isEqualTo(status);
		assertThat(body.status()).isEqualTo(status.value());
		assertThat(body.error()).isEqualTo(error);
		assertThat(body.message()).isEqualTo(message);
		assertThat(body.path()).isEqualTo("/api/categories/15");
		assertThat(body.timestamp()).isNotNull().isBeforeOrEqualTo(Instant.now().plusSeconds(5));
		assertThat(body.fieldErrors()).isEmpty();
		return body;
	}

	private void assertSafeBody(ErrorResponse body, String forbidden) throws Exception {
		JsonNode json = jsonMapper.readTree(jsonMapper.writeValueAsString(body));
		assertThat(json.hasNonNull("timestamp")).isTrue();
		assertThat(json.has("status")).isTrue();
		assertThat(json.hasNonNull("error")).isTrue();
		assertThat(json.hasNonNull("message")).isTrue();
		assertThat(json.hasNonNull("path")).isTrue();
		assertThat(json.get("fieldErrors").isArray()).isTrue();
		assertThat(json.toString()).doesNotContain(forbidden);
	}

}
