package com.expensetracker.exception;

public class TransactionNotFoundException extends RuntimeException {

	public static final String MESSAGE = "Transaction not found";

	public TransactionNotFoundException() {
		super(MESSAGE);
	}

}
