package com.expensetracker.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.expensetracker.entity.TransactionType;
import com.expensetracker.util.TransactionTextNormalizer;
import com.expensetracker.validation.StrictTransactionAmountDeserializer;
import com.expensetracker.validation.StrictTransactionCategoryIdDeserializer;
import com.expensetracker.validation.StrictTransactionDescriptionDeserializer;
import com.expensetracker.validation.StrictTransactionLocalDateDeserializer;
import com.expensetracker.validation.StrictTransactionTypeNameDeserializer;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

public record TransactionRequest(

		@NotNull(message = "Transaction amount is required")
		@DecimalMin(value = "0.01", message = "Transaction amount must be at least 0.01")
		@DecimalMax(value = "9999999999999.99", message = "Transaction amount must be at most 9999999999999.99")
		@Digits(integer = 13, fraction = 2, message = "Transaction amount must have at most 13 integer digits and 2 decimal places")
		@JsonDeserialize(using = StrictTransactionAmountDeserializer.class)
		BigDecimal amount,

		@NotNull(message = "Transaction type is required")
		@JsonDeserialize(using = StrictTransactionTypeNameDeserializer.class)
		TransactionType type,

		@Size(max = 500, message = "Transaction description must be at most 500 characters")
		@JsonDeserialize(using = StrictTransactionDescriptionDeserializer.class)
		String description,

		@NotNull(message = "Transaction date is required")
		@JsonDeserialize(using = StrictTransactionLocalDateDeserializer.class)
		LocalDate transactionDate,

		@NotNull(message = "Transaction category id is required")
		@Positive(message = "Transaction category id must be positive")
		@JsonDeserialize(using = StrictTransactionCategoryIdDeserializer.class)
		Long categoryId

) {

	public TransactionRequest {
		description = TransactionTextNormalizer.normalizeDescription(description);
	}

}
