package com.expensetracker.exception;

public class CategoryNotFoundException extends RuntimeException {

	public static final String MESSAGE = "Category not found";

	public CategoryNotFoundException() {
		super(MESSAGE);
	}

}
