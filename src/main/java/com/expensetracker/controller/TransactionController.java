package com.expensetracker.controller;

import java.net.URI;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.expensetracker.dto.request.TransactionRequest;
import com.expensetracker.dto.response.TransactionPageResponse;
import com.expensetracker.dto.response.TransactionResponse;
import com.expensetracker.exception.InvalidTransactionRequestException;
import com.expensetracker.service.TransactionService;
import com.expensetracker.validation.TransactionHttpQueryParser;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

	private final TransactionService transactionService;

	public TransactionController(TransactionService transactionService) {
		this.transactionService = transactionService;
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<TransactionResponse> createTransaction(
			Authentication authentication,
			@Valid @RequestBody TransactionRequest request) {
		TransactionResponse response = transactionService.createTransaction(authenticatedEmail(authentication),
				requireRequest(request));
		return ResponseEntity.created(URI.create("/api/transactions/" + response.id())).body(response);
	}

	@GetMapping
	public TransactionPageResponse getTransactions(Authentication authentication, HttpServletRequest request) {
		return transactionService.getTransactions(authenticatedEmail(authentication),
				TransactionHttpQueryParser.parse(request));
	}

	@GetMapping("/{id}")
	public TransactionResponse getTransaction(Authentication authentication, @PathVariable String id) {
		return transactionService.getTransaction(authenticatedEmail(authentication), parseTransactionId(id));
	}

	@PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
	public TransactionResponse updateTransaction(
			Authentication authentication,
			@PathVariable String id,
			@Valid @RequestBody TransactionRequest request) {
		return transactionService.updateTransaction(authenticatedEmail(authentication), parseTransactionId(id),
				requireRequest(request));
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteTransaction(Authentication authentication, @PathVariable String id) {
		transactionService.deleteTransaction(authenticatedEmail(authentication), parseTransactionId(id));
	}

	/**
	 * Accepts only a canonical positive decimal id: no sign, no leading zero,
	 * and no value above {@link Long#MAX_VALUE}.
	 */
	static long parseTransactionId(String raw) {
		if (raw == null || !raw.matches("[1-9][0-9]{0,18}")) {
			throw invalidParameter("id");
		}
		try {
			return Long.parseLong(raw);
		}
		catch (NumberFormatException exception) {
			throw invalidParameter("id");
		}
	}

	private static TransactionRequest requireRequest(TransactionRequest request) {
		if (request == null) {
			throw new InvalidTransactionRequestException(List.of("request: Transaction request is required"));
		}
		return request;
	}

	private static String authenticatedEmail(Authentication authentication) {
		if (authentication == null) {
			throw new UsernameNotFoundException("User not found");
		}
		String email = authentication.getName();
		if (email == null || email.isBlank()) {
			throw new UsernameNotFoundException("User not found");
		}
		return email;
	}

	private static MethodArgumentTypeMismatchException invalidParameter(String name) {
		return new MethodArgumentTypeMismatchException(
				null,
				Long.class,
				name,
				null,
				new IllegalArgumentException("invalid request parameter"));
	}

}
