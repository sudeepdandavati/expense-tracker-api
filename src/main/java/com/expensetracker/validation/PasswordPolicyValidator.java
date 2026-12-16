package com.expensetracker.validation;

import java.nio.charset.StandardCharsets;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class PasswordPolicyValidator implements ConstraintValidator<ValidPassword, String> {

	static final int MIN_LENGTH = 8;

	static final int MAX_UTF8_BYTES = 72;

	@Override
	public boolean isValid(String password, ConstraintValidatorContext context) {
		if (password == null) {
			return false;
		}
		if (password.isEmpty() || password.isBlank()) {
			return false;
		}
		if (password.length() < MIN_LENGTH) {
			return false;
		}
		return password.getBytes(StandardCharsets.UTF_8).length <= MAX_UTF8_BYTES;
	}

}