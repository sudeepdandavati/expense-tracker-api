package com.expensetracker.mapper;

import com.expensetracker.dto.response.TransactionResponse;
import com.expensetracker.entity.Transaction;

/**
 * Maps a persisted transaction to the approved public response. Category id
 * and name come from the current associated category. Callers must load that
 * association before mapping.
 */
public final class TransactionMapper {

	private TransactionMapper() {
	}

	public static TransactionResponse toResponse(Transaction transaction) {
		return new TransactionResponse(
				transaction.getId(),
				transaction.getAmount(),
				transaction.getType(),
				transaction.getDescription(),
				transaction.getTransactionDate(),
				transaction.getCategory().getId(),
				transaction.getCategory().getName(),
				transaction.getCreatedAt(),
				transaction.getUpdatedAt());
	}

}
