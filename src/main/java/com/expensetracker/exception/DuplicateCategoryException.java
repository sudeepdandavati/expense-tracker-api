package com.expensetracker.exception;

public class DuplicateCategoryException extends RuntimeException {

	public static final String MESSAGE = "Category with this name and type already exists";

	public DuplicateCategoryException() {
		super(MESSAGE);
	}

	public DuplicateCategoryException(Throwable cause) {
		super(MESSAGE, cause);
	}

}
