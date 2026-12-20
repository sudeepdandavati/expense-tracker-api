package com.expensetracker.dto.response;

import java.time.LocalDateTime;

import com.expensetracker.entity.TransactionType;

public record CategoryResponse(

		Long id,

		String name,

		TransactionType type,

		String description,

		LocalDateTime createdAt,

		LocalDateTime updatedAt

) {
}
