package com.expensetracker.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.expensetracker.entity.TransactionType;

public record TransactionResponse(

		Long id,

		BigDecimal amount,

		TransactionType type,

		String description,

		LocalDate transactionDate,

		Long categoryId,

		String categoryName,

		LocalDateTime createdAt,

		LocalDateTime updatedAt

) {
}
