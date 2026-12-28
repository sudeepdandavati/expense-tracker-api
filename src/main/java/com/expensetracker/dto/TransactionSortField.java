package com.expensetracker.dto;

import java.util.Arrays;
import java.util.Optional;

public enum TransactionSortField {

	TRANSACTION_DATE("transactionDate"),
	AMOUNT("amount"),
	CREATED_AT("createdAt"),
	ID("id");

	private final String parameterName;

	TransactionSortField(String parameterName) {
		this.parameterName = parameterName;
	}

	public String parameterName() {
		return parameterName;
	}

	public static Optional<TransactionSortField> fromParameter(String value) {
		if (value == null) {
			return Optional.empty();
		}
		return Arrays.stream(values())
				.filter(field -> field.parameterName.equals(value))
				.findFirst();
	}

}
