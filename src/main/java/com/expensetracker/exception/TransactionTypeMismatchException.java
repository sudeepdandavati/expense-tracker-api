package com.expensetracker.exception;

public class TransactionTypeMismatchException extends RuntimeException {

	public static final String MESSAGE = "Transaction type must match category type";

	public TransactionTypeMismatchException() {
		super(MESSAGE);
	}

}
