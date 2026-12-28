package com.expensetracker.exception;

import java.util.List;
import java.util.Objects;

public class InvalidTransactionRequestException extends RuntimeException {

	public static final String MESSAGE = "Transaction request is invalid";

	private final List<String> errors;

	public InvalidTransactionRequestException(List<String> errors) {
		super(MESSAGE);
		this.errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
	}

	public List<String> errors() {
		return errors;
	}

}
