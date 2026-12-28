package com.expensetracker.validation;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.expensetracker.dto.request.TransactionRequest;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

/**
 * Canonical validation path for a {@link TransactionRequest}.
 *
 * <p>Bean Validation covers required fields, monetary range and scale,
 * description length, and positive category ids. The injectable {@link Clock}
 * applies the UTC future-date restriction. This class performs no database
 * queries. Service and controller wiring remain pending.
 */
public final class TransactionRequestValidator {

	public static final String FUTURE_DATE_MESSAGE = "Transaction date must not be in the future";

	public static final String UNSUPPORTED_DATE_MESSAGE = "Transaction date is outside the supported range";

	private final Validator validator;

	private final Clock clock;

	public TransactionRequestValidator(Validator validator, Clock clock) {
		this.validator = Objects.requireNonNull(validator, "validator");
		this.clock = Objects.requireNonNull(clock, "clock");
	}

	public List<String> validate(TransactionRequest request) {
		Objects.requireNonNull(request, "request");
		List<String> errors = new ArrayList<>();
		Set<ConstraintViolation<TransactionRequest>> violations = validator.validate(request);
		for (ConstraintViolation<TransactionRequest> violation : violations) {
			errors.add(violation.getPropertyPath() + ": " + violation.getMessage());
		}
		if (request.transactionDate() != null) {
			if (!TransactionDateRules.isSupportedStoredDate(request.transactionDate())) {
				errors.add("transactionDate: " + UNSUPPORTED_DATE_MESSAGE);
			}
			else if (TransactionDateRules.isFutureStoredDate(request.transactionDate(), clock)) {
				errors.add("transactionDate: " + FUTURE_DATE_MESSAGE);
			}
		}
		return List.copyOf(errors);
	}

	public boolean isValid(TransactionRequest request) {
		return validate(request).isEmpty();
	}

}
