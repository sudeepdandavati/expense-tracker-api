package com.expensetracker.exception;

public class InvalidTransactionIdException extends RuntimeException {

	public static final String MESSAGE = "Transaction id must be a positive number";

	public InvalidTransactionIdException() {
		super(MESSAGE);
	}

}
