package com.expensetracker.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.lang.reflect.RecordComponent;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.expensetracker.dto.response.CategoryResponse;
import com.expensetracker.entity.Category;
import com.expensetracker.entity.TransactionType;

class CategoryMapperTest {

	@ParameterizedTest
	@EnumSource(TransactionType.class)
	void toResponse_mapsApprovedFieldsAndPreservesTimestamps(TransactionType type) {
		LocalDateTime createdAt = LocalDateTime.of(2026, 12, 16, 9, 30);
		LocalDateTime updatedAt = LocalDateTime.of(2026, 12, 16, 11, 45);
		Category category = category(15L, "Groceries", type, "Weekly food", createdAt, updatedAt);

		CategoryResponse response = CategoryMapper.toResponse(category);

		assertThat(response.id()).isEqualTo(15L);
		assertThat(response.name()).isEqualTo("Groceries");
		assertThat(response.type()).isEqualTo(type);
		assertThat(response.description()).isEqualTo("Weekly food");
		assertThat(response.createdAt()).isEqualTo(createdAt);
		assertThat(response.updatedAt()).isEqualTo(updatedAt);
		assertThat(category.getId()).isEqualTo(15L);
		assertThat(category.getName()).isEqualTo("Groceries");
		assertThat(category.getType()).isEqualTo(type);
		assertThat(category.getDescription()).isEqualTo("Weekly food");
		assertThat(category.getCreatedAt()).isSameAs(createdAt);
		assertThat(category.getUpdatedAt()).isSameAs(updatedAt);
	}

	@Test
	void toResponse_mapsNullDescription() {
		Category category = category(4L, "Salary", TransactionType.INCOME, null,
				LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0));

		assertThat(CategoryMapper.toResponse(category).description()).isNull();
	}

	@Test
	void toResponse_doesNotReadUserOrTransactions() {
		Category category = spy(category(8L, "Rent", TransactionType.EXPENSE, null,
				LocalDateTime.of(2026, 2, 1, 8, 0), LocalDateTime.of(2026, 2, 1, 8, 0)));

		CategoryMapper.toResponse(category);

		verify(category, never()).getUser();
		verify(category, never()).getTransactions();
	}

	@Test
	void responseRecordContainsExactlyTheApprovedFields() {
		assertThat(CategoryResponse.class.getRecordComponents())
				.extracting(RecordComponent::getName)
				.containsExactly("id", "name", "type", "description", "createdAt", "updatedAt");
	}

	@Test
	void toResponse_rejectsNullCategoryLikeUserMapper() {
		assertThatThrownBy(() -> CategoryMapper.toResponse(null)).isInstanceOf(NullPointerException.class);
	}

	private static Category category(Long id, String name, TransactionType type, String description,
			LocalDateTime createdAt, LocalDateTime updatedAt) {
		Category category = new Category(name, type, description, null);
		category.setId(id);
		category.setCreatedAt(createdAt);
		category.setUpdatedAt(updatedAt);
		return category;
	}

}
