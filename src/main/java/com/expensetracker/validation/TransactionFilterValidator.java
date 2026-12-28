package com.expensetracker.validation;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.dto.TransactionSortDirection;
import com.expensetracker.dto.TransactionSortField;

/**
 * Typed filter validation. This class does not parse raw HTTP query strings
 * and cannot detect repeated query parameters.
 */
public final class TransactionFilterValidator {

	public static final int MAX_SIZE = 100;

	private TransactionFilterValidator() {
	}

	public static List<String> validate(TransactionFilter filter) {
		Objects.requireNonNull(filter, "filter");
		TransactionFilter resolved = filter.withDefaults();
		List<String> errors = new ArrayList<>();

		if (resolved.page() < 0) {
			errors.add("page: Transaction page must be nonnegative");
		}
		if (resolved.size() < 1 || resolved.size() > MAX_SIZE) {
			errors.add("size: Transaction page size must be between 1 and 100");
		}
		if (resolved.page() >= 0 && resolved.size() >= 1 && resolved.size() <= MAX_SIZE) {
			long offset = (long) resolved.page() * resolved.size();
			if (offset > Integer.MAX_VALUE) {
				errors.add("page: Transaction page offset is too large");
			}
		}
		if (resolved.categoryId() != null && resolved.categoryId() <= 0) {
			errors.add("categoryId: Transaction category id must be positive");
		}
		if (resolved.startDate() != null && !TransactionDateRules.isSupportedFilterDate(resolved.startDate())) {
			errors.add("startDate: Transaction start date is outside the supported range");
		}
		if (resolved.endDate() != null && !TransactionDateRules.isSupportedFilterDate(resolved.endDate())) {
			errors.add("endDate: Transaction end date is outside the supported range");
		}
		if (resolved.startDate() != null && resolved.endDate() != null
				&& TransactionDateRules.isSupportedFilterDate(resolved.startDate())
				&& TransactionDateRules.isSupportedFilterDate(resolved.endDate())
				&& resolved.startDate().isAfter(resolved.endDate())) {
			errors.add("startDate: Transaction start date must not be after end date");
		}
		if (TransactionSortField.fromParameter(resolved.sortBy()).isEmpty()) {
			errors.add("sortBy: Transaction sort field is not allowed");
		}
		if (TransactionSortDirection.fromParameter(resolved.sortDirection()).isEmpty()) {
			errors.add("sortDirection: Transaction sort direction must be ASC or DESC");
		}
		return List.copyOf(errors);
	}

	public static boolean isValid(TransactionFilter filter) {
		return validate(filter).isEmpty();
	}

	public static long offset(TransactionFilter filter) {
		TransactionFilter resolved = filter.withDefaults();
		return (long) resolved.page() * resolved.size();
	}

}
