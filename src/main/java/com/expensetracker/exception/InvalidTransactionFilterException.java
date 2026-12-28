package com.expensetracker.exception;

import java.util.List;
import java.util.Objects;

public class InvalidTransactionFilterException extends RuntimeException {

	public static final String MESSAGE = "Transaction filter is invalid";

	private final List<String> errors;

	public InvalidTransactionFilterException(List<String> errors) {
		super(MESSAGE);
		this.errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
	}

	public List<String> errors() {
		return errors;
	}

}
