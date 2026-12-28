package com.expensetracker.dto;

import java.time.LocalDate;

import com.expensetracker.entity.TransactionType;

/**
 * Typed list-filter model. Raw HTTP query parsing, repeated-parameter
 * detection, and empty-parameter rejection belong to the future controller.
 */
public record TransactionFilter(

		Integer page,

		Integer size,

		TransactionType type,

		Long categoryId,

		LocalDate startDate,

		LocalDate endDate,

		String sortBy,

		String sortDirection

) {

	public static final int DEFAULT_PAGE = 0;

	public static final int DEFAULT_SIZE = 20;

	public static final String DEFAULT_SORT_BY = "transactionDate";

	public static final String DEFAULT_SORT_DIRECTION = "DESC";

	public static TransactionFilter defaults() {
		return new TransactionFilter(null, null, null, null, null, null, null, null).withDefaults();
	}

	public TransactionFilter withDefaults() {
		return new TransactionFilter(
				page == null ? DEFAULT_PAGE : page,
				size == null ? DEFAULT_SIZE : size,
				type,
				categoryId,
				startDate,
				endDate,
				sortBy == null ? DEFAULT_SORT_BY : sortBy,
				sortDirection == null ? DEFAULT_SORT_DIRECTION : sortDirection);
	}

}
