package com.expensetracker.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CategoryExceptionsTest {

	@Test
	void categoryNotFoundException_usesTheFixedMessage() {
		CategoryNotFoundException exception = new CategoryNotFoundException();

		assertThat(exception).isInstanceOf(RuntimeException.class);
		assertThat(exception.getMessage()).isEqualTo("Category not found");
	}

	@Test
	void categoryNotFoundException_doesNotExposeIdentifiers() {
		String message = new CategoryNotFoundException().getMessage();

		assertThat(message).doesNotContain("42");
		assertThat(message).doesNotContain("@");
		assertThat(message).doesNotContain("user");
	}

	@Test
	void duplicateCategoryException_usesTheFixedMessage() {
		assertThat(new DuplicateCategoryException().getMessage())
				.isEqualTo("Category with this name and type already exists");
	}

	@Test
	void duplicateCategoryException_preservesTheCauseWithoutPublishingIt() {
		IllegalStateException cause = new IllegalStateException("Duplicate entry 'Food' for key 'uk_categories_user_name_type'");
		DuplicateCategoryException exception = new DuplicateCategoryException(cause);

		assertThat(exception.getCause()).isSameAs(cause);
		assertThat(exception.getMessage()).isEqualTo(DuplicateCategoryException.MESSAGE);
		assertThat(exception.getMessage()).doesNotContain("Food");
		assertThat(exception.getMessage()).doesNotContain("uk_categories_user_name_type");
	}

	@Test
	void categoryInUseException_usesTheDeleteMessage() {
		CategoryInUseException exception = CategoryInUseException.of(CategoryInUseException.Reason.DELETE);

		assertThat(exception.reason()).isEqualTo(CategoryInUseException.Reason.DELETE);
		assertThat(exception.getMessage()).isEqualTo(CategoryInUseException.DELETE_MESSAGE);
	}

	@Test
	void categoryInUseException_usesTheTypeChangeMessage() {
		CategoryInUseException exception = CategoryInUseException.of(CategoryInUseException.Reason.TYPE_CHANGE);

		assertThat(exception.reason()).isEqualTo(CategoryInUseException.Reason.TYPE_CHANGE);
		assertThat(exception.getMessage()).isEqualTo(CategoryInUseException.TYPE_CHANGE_MESSAGE);
	}

	@Test
	void categoryInUseException_rejectsANullReason() {
		assertThatThrownBy(() -> CategoryInUseException.of(null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Category in-use reason is required");
	}

	@Test
	void categoryInUseException_preservesTheCauseWithoutPublishingIt() {
		IllegalStateException cause = new IllegalStateException("transaction 91 for user 7");
		CategoryInUseException exception = CategoryInUseException.of(CategoryInUseException.Reason.DELETE, cause);

		assertThat(exception.getCause()).isSameAs(cause);
		assertThat(exception.getMessage()).isEqualTo(CategoryInUseException.DELETE_MESSAGE);
		assertThat(exception.getMessage()).doesNotContain("91");
		assertThat(exception.getMessage()).doesNotContain("user");
	}

}
