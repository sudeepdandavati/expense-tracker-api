package com.expensetracker.exception;

import java.util.Locale;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

public final class DuplicateEmailConstraintDetector {

	private static final String USERS_EMAIL_CONSTRAINT = "uk_users_email";

	private DuplicateEmailConstraintDetector() {
	}

	public static boolean isDuplicateEmailViolation(DataIntegrityViolationException exception) {
		Throwable current = exception;
		while (current != null) {
			if (current instanceof ConstraintViolationException constraintViolation) {
				if (isUsersEmailConstraint(constraintViolation.getConstraintName())) {
					return true;
				}
			}
			String message = current.getMessage();
			if (message != null && isUsersEmailMessage(message)) {
				return true;
			}
			current = current.getCause();
		}
		return false;
	}

	private static boolean isUsersEmailConstraint(String constraintName) {
		if (constraintName == null) {
			return false;
		}
		String normalized = constraintName.toLowerCase(Locale.ROOT);
		return normalized.contains(USERS_EMAIL_CONSTRAINT);
	}

	private static boolean isUsersEmailMessage(String message) {
		String normalized = message.toLowerCase(Locale.ROOT);
		return normalized.contains(USERS_EMAIL_CONSTRAINT)
				|| (normalized.contains("unique") && normalized.contains("email") && normalized.contains("users"));
	}

}