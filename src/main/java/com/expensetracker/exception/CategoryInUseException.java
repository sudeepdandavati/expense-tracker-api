package com.expensetracker.exception;

public class CategoryInUseException extends RuntimeException {

	public static final String DELETE_MESSAGE = "Category cannot be deleted because it is used by transactions";

	public static final String TYPE_CHANGE_MESSAGE = "Category type cannot be changed because it is used by transactions";

	private final Reason reason;

	private CategoryInUseException(Reason reason, Throwable cause) {
		super(message(reason), cause);
		this.reason = reason;
	}

	public static CategoryInUseException of(Reason reason) {
		return of(reason, null);
	}

	public static CategoryInUseException of(Reason reason, Throwable cause) {
		if (reason == null) {
			throw new IllegalArgumentException("Category in-use reason is required");
		}
		return new CategoryInUseException(reason, cause);
	}

	public Reason reason() {
		return reason;
	}

	private static String message(Reason reason) {
		return switch (reason) {
			case DELETE -> DELETE_MESSAGE;
			case TYPE_CHANGE -> TYPE_CHANGE_MESSAGE;
		};
	}

	public enum Reason {
		DELETE,
		TYPE_CHANGE
	}

}
