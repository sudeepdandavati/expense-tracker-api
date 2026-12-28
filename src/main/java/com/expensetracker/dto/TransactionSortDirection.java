package com.expensetracker.dto;

import java.util.Arrays;
import java.util.Optional;

public enum TransactionSortDirection {

	ASC,
	DESC;

	public static Optional<TransactionSortDirection> fromParameter(String value) {
		if (value == null) {
			return Optional.empty();
		}
		return Arrays.stream(values())
				.filter(direction -> direction.name().equals(value))
				.findFirst();
	}

}
