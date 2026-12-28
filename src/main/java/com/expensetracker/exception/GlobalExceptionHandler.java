package com.expensetracker.exception;

import java.util.List;
import java.util.Objects;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.expensetracker.dto.response.ErrorResponse;
import com.expensetracker.dto.response.ErrorResponse.FieldErrorDetail;

import jakarta.servlet.http.HttpServletRequest;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final String GENERIC_SERVER_ERROR = "An unexpected error occurred";

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorResponse> handleValidation(
			MethodArgumentNotValidException exception,
			HttpServletRequest request) {
		List<ErrorResponse.FieldErrorDetail> fieldErrors = exception.getBindingResult().getFieldErrors().stream()
				.map(this::toFieldErrorDetail)
				.toList();
		ErrorResponse body = ErrorResponse.withFieldErrors(
				HttpStatus.BAD_REQUEST.value(),
				"Bad Request",
				"Validation failed",
				request.getRequestURI(),
				fieldErrors);
		return ResponseEntity.badRequest().body(body);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ErrorResponse> handleMalformedJson(
			HttpServletRequest request) {
		return ResponseEntity.badRequest().body(ErrorResponse.of(
				HttpStatus.BAD_REQUEST.value(),
				"Bad Request",
				"Malformed JSON request body",
				request.getRequestURI()));
	}

	@ExceptionHandler(CategoryNotFoundException.class)
	public ResponseEntity<ErrorResponse> handleCategoryNotFound(
			CategoryNotFoundException exception,
			HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of(
				HttpStatus.NOT_FOUND.value(),
				"Not Found",
				exception.getMessage(),
				request.getRequestURI()));
	}

	@ExceptionHandler(TransactionNotFoundException.class)
	public ResponseEntity<ErrorResponse> handleTransactionNotFound(
			TransactionNotFoundException exception,
			HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of(
				HttpStatus.NOT_FOUND.value(),
				"Not Found",
				exception.getMessage(),
				request.getRequestURI()));
	}

	@ExceptionHandler(TransactionTypeMismatchException.class)
	public ResponseEntity<ErrorResponse> handleTransactionTypeMismatch(
			TransactionTypeMismatchException exception,
			HttpServletRequest request) {
		return ResponseEntity.badRequest().body(ErrorResponse.of(
				HttpStatus.BAD_REQUEST.value(),
				"Bad Request",
				exception.getMessage(),
				request.getRequestURI()));
	}

	@ExceptionHandler(InvalidTransactionIdException.class)
	public ResponseEntity<ErrorResponse> handleInvalidTransactionId(
			InvalidTransactionIdException exception,
			HttpServletRequest request) {
		return ResponseEntity.badRequest().body(ErrorResponse.of(
				HttpStatus.BAD_REQUEST.value(),
				"Bad Request",
				exception.getMessage(),
				request.getRequestURI()));
	}

	@ExceptionHandler(InvalidTransactionFilterException.class)
	public ResponseEntity<ErrorResponse> handleInvalidTransactionFilter(
			InvalidTransactionFilterException exception,
			HttpServletRequest request) {
		return ResponseEntity.badRequest().body(ErrorResponse.withFieldErrors(
				HttpStatus.BAD_REQUEST.value(),
				"Bad Request",
				exception.getMessage(),
				request.getRequestURI(),
				toTransactionFieldErrors(exception.errors())));
	}

	@ExceptionHandler(InvalidTransactionRequestException.class)
	public ResponseEntity<ErrorResponse> handleInvalidTransactionRequest(
			InvalidTransactionRequestException exception,
			HttpServletRequest request) {
		return ResponseEntity.badRequest().body(ErrorResponse.withFieldErrors(
				HttpStatus.BAD_REQUEST.value(),
				"Bad Request",
				exception.getMessage(),
				request.getRequestURI(),
				toTransactionFieldErrors(exception.errors())));
	}

	@ExceptionHandler(DuplicateCategoryException.class)
	public ResponseEntity<ErrorResponse> handleDuplicateCategory(
			DuplicateCategoryException exception,
			HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(ErrorResponse.of(
				HttpStatus.CONFLICT.value(),
				"Conflict",
				exception.getMessage(),
				request.getRequestURI()));
	}

	@ExceptionHandler(CategoryInUseException.class)
	public ResponseEntity<ErrorResponse> handleCategoryInUse(
			CategoryInUseException exception,
			HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(ErrorResponse.of(
				HttpStatus.CONFLICT.value(),
				"Conflict",
				exception.getMessage(),
				request.getRequestURI()));
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<ErrorResponse> handleTypeMismatch(
			MethodArgumentTypeMismatchException exception,
			HttpServletRequest request) {
		Objects.requireNonNull(exception);
		return invalidRequestParameter(request);
	}

	@ExceptionHandler(HandlerMethodValidationException.class)
	public ResponseEntity<ErrorResponse> handleMethodValidation(
			HandlerMethodValidationException exception,
			HttpServletRequest request) {
		if (exception.isForReturnValue()) {
			return internalError(request);
		}
		return invalidRequestParameter(request);
	}

	@ExceptionHandler(DuplicateEmailException.class)
	public ResponseEntity<ErrorResponse> handleDuplicateEmail(
			DuplicateEmailException exception,
			HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(ErrorResponse.of(
				HttpStatus.CONFLICT.value(),
				"Conflict",
				exception.getMessage(),
				request.getRequestURI()));
	}

	@ExceptionHandler(BadCredentialsException.class)
	public ResponseEntity<ErrorResponse> handleBadCredentials(
			BadCredentialsException exception,
			HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ErrorResponse.of(
				HttpStatus.UNAUTHORIZED.value(),
				"Unauthorized",
				exception.getMessage(),
				request.getRequestURI()));
	}

	@ExceptionHandler(UsernameNotFoundException.class)
	public ResponseEntity<ErrorResponse> handleMissingAuthenticatedUser(
			UsernameNotFoundException exception,
			HttpServletRequest request) {
		Objects.requireNonNull(exception);
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
				.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
				.body(ErrorResponse.of(
						HttpStatus.UNAUTHORIZED.value(),
						"Unauthorized",
						"Authentication is required",
						request.getRequestURI()));
	}

	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	public ResponseEntity<ErrorResponse> handleUnsupportedMediaType(
			HttpMediaTypeNotSupportedException exception,
			HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).body(ErrorResponse.of(
				HttpStatus.UNSUPPORTED_MEDIA_TYPE.value(),
				"Unsupported Media Type",
				"Unsupported media type",
				request.getRequestURI()));
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleUnexpected(
			Exception exception,
			HttpServletRequest request) {
		Objects.requireNonNull(exception);
		return internalError(request);
	}

	private ResponseEntity<ErrorResponse> invalidRequestParameter(HttpServletRequest request) {
		return ResponseEntity.badRequest().body(ErrorResponse.of(
				HttpStatus.BAD_REQUEST.value(),
				"Bad Request",
				"Invalid request parameter",
				request.getRequestURI()));
	}

	private ResponseEntity<ErrorResponse> internalError(HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ErrorResponse.of(
				HttpStatus.INTERNAL_SERVER_ERROR.value(),
				"Internal Server Error",
				GENERIC_SERVER_ERROR,
				request.getRequestURI()));
	}

	private ErrorResponse.FieldErrorDetail toFieldErrorDetail(FieldError fieldError) {
		String fieldName = fieldError.getField();
		String message = "password".equals(fieldName)
				? "Password does not meet requirements"
				: fieldError.getDefaultMessage();
		return new ErrorResponse.FieldErrorDetail(fieldName, message);
	}

	private static List<FieldErrorDetail> toTransactionFieldErrors(List<String> errors) {
		return errors.stream().map(GlobalExceptionHandler::toTransactionFieldError).toList();
	}

	private static FieldErrorDetail toTransactionFieldError(String error) {
		int separator = error.indexOf(": ");
		if (separator <= 0) {
			return new FieldErrorDetail("", error);
		}
		return new FieldErrorDetail(error.substring(0, separator), error.substring(separator + 2));
	}

}