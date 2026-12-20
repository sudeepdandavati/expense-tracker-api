package com.expensetracker.dto.request;

import com.expensetracker.entity.TransactionType;
import com.expensetracker.util.CategoryTextNormalizer;
import com.expensetracker.validation.StrictCategoryStringDeserializer;
import com.expensetracker.validation.StrictTransactionTypeDeserializer;

import jakarta.validation.constraints.NotBlank;
import tools.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CategoryCreateRequest(

		@NotBlank(message = "Category name is required")
		@Size(max = 100, message = "Category name must be at most 100 characters")
		@JsonDeserialize(using = StrictCategoryStringDeserializer.class)
		String name,

		@NotNull(message = "Category type is required")
		@JsonDeserialize(using = StrictTransactionTypeDeserializer.class)
		TransactionType type,

		@Size(max = 255, message = "Category description must be at most 255 characters")
		@JsonDeserialize(using = StrictCategoryStringDeserializer.class)
		String description

) {

	public CategoryCreateRequest {
		name = CategoryTextNormalizer.normalizeName(name);
		description = CategoryTextNormalizer.normalizeDescription(description);
	}

}
