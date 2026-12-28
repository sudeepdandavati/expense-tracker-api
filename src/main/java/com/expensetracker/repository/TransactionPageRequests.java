package com.expensetracker.repository;

import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.dto.TransactionSortDirection;
import com.expensetracker.dto.TransactionSortField;
import com.expensetracker.validation.TransactionFilterValidator;

/**
 * Builds a database {@link Pageable} from a validated {@link TransactionFilter}.
 * Sort properties come only from the approved allowlist of
 * {@code transactionDate}, {@code amount}, {@code createdAt}, and {@code id}.
 * When the primary sort is not {@code id}, {@code id DESC} is always appended
 * as the deterministic tie-breaker. Sorting directly by {@code id} uses only
 * the requested direction. The default is {@code transactionDate DESC, id DESC}.
 */
public final class TransactionPageRequests {

	private TransactionPageRequests() {
	}

	public static Pageable from(TransactionFilter filter) {
		List<String> errors = TransactionFilterValidator.validate(filter);
		if (!errors.isEmpty()) {
			throw new IllegalArgumentException("Transaction filter is invalid");
		}
		TransactionFilter resolved = filter.withDefaults();
		TransactionSortField sortField = TransactionSortField.fromParameter(resolved.sortBy()).orElseThrow();
		TransactionSortDirection sortDirection = TransactionSortDirection.fromParameter(resolved.sortDirection())
				.orElseThrow();
		Sort.Direction direction = Sort.Direction.valueOf(sortDirection.name());
		Sort sort = Sort.by(direction, entityProperty(sortField));
		if (sortField != TransactionSortField.ID) {
			sort = sort.and(Sort.by(Sort.Direction.DESC, "id"));
		}
		return PageRequest.of(resolved.page(), resolved.size(), sort);
	}

	static String entityProperty(TransactionSortField sortField) {
		return switch (sortField) {
			case TRANSACTION_DATE -> "transactionDate";
			case AMOUNT -> "amount";
			case CREATED_AT -> "createdAt";
			case ID -> "id";
		};
	}

}
