package com.expensetracker.mapper;

import com.expensetracker.dto.response.CategoryResponse;
import com.expensetracker.entity.Category;

public final class CategoryMapper {

	private CategoryMapper() {
	}

	public static CategoryResponse toResponse(Category category) {
		return new CategoryResponse(
				category.getId(),
				category.getName(),
				category.getType(),
				category.getDescription(),
				category.getCreatedAt(),
				category.getUpdatedAt());
	}

}
