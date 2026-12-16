package com.expensetracker.validation;

import java.nio.charset.StandardCharsets;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class LoginPasswordPolicyValidator implements ConstraintValidator<ValidLoginPassword, String> {

	static final int MAX_UTF8_BYTES = PasswordPolicyValidator.MAX_UTF8_BYTES;

	@Override
	public boolean isValid(String password, ConstraintValidatorContext context) {
		if (password == null) {
			return false;
		}
		if (password.isEmpty() || password.isBlank()) {
			return false;
		}
		return password.getBytes(StandardCharsets.UTF_8).length <= MAX_UTF8_BYTES;
	}

}