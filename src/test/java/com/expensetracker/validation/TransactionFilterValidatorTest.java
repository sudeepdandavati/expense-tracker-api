package com.expensetracker.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.entity.TransactionType;

class TransactionFilterValidatorTest {

	@Test
	void defaultsAreApplied() {
		TransactionFilter filter = TransactionFilter.defaults();

		assertThat(filter.page()).isZero();
		assertThat(filter.size()).isEqualTo(20);
		assertThat(filter.sortBy()).isEqualTo("transactionDate");
		assertThat(filter.sortDirection()).isEqualTo("DESC");
		assertThat(filter.type()).isNull();
		assertThat(filter.categoryId()).isNull();
		assertThat(filter.startDate()).isNull();
		assertThat(filter.endDate()).isNull();
		assertThat(TransactionFilterValidator.isValid(filter)).isTrue();
	}

	@Test
	void validCombinedFiltersAreAccepted() {
		TransactionFilter filter = new TransactionFilter(1, 50, TransactionType.EXPENSE, 4L,
				LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), "amount", "ASC");

		assertThat(TransactionFilterValidator.isValid(filter)).isTrue();
		assertThat(TransactionFilterValidator.offset(filter)).isEqualTo(50L);
	}

	@Test
	void singleDateBoundaryAndEqualDatesAreAccepted() {
		assertThat(TransactionFilterValidator.isValid(filterWithDates(LocalDate.of(2026, 12, 21), null))).isTrue();
		assertThat(TransactionFilterValidator.isValid(filterWithDates(null, LocalDate.of(2026, 12, 21)))).isTrue();
		assertThat(TransactionFilterValidator.isValid(
				filterWithDates(LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 21)))).isTrue();
	}

	@Test
	void reversedDateRangeIsRejected() {
		assertThat(TransactionFilterValidator.validate(
				filterWithDates(LocalDate.of(2026, 12, 22), LocalDate.of(2026, 12, 21))))
				.anyMatch(error -> error.startsWith("startDate:"));
	}

	@Test
	void futureFilterDatesAreAllowed() {
		assertThat(TransactionFilterValidator.isValid(
				filterWithDates(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31)))).isTrue();
	}

	@Test
	void negativePageAndInvalidSizesAreRejected() {
		assertThat(TransactionFilterValidator.validate(
				new TransactionFilter(-1, 20, null, null, null, null, "id", "DESC")))
				.anyMatch(error -> error.startsWith("page:"));
		assertThat(TransactionFilterValidator.validate(
				new TransactionFilter(0, 0, null, null, null, null, "id", "DESC")))
				.anyMatch(error -> error.startsWith("size:"));
		assertThat(TransactionFilterValidator.validate(
				new TransactionFilter(0, 101, null, null, null, null, "id", "DESC")))
				.anyMatch(error -> error.startsWith("size:"));
		assertThat(TransactionFilterValidator.isValid(
				new TransactionFilter(0, 100, null, null, null, null, "id", "DESC"))).isTrue();
	}

	@Test
	void invalidCategoryIdIsRejected() {
		assertThat(TransactionFilterValidator.validate(
				new TransactionFilter(0, 20, null, 0L, null, null, "id", "DESC")))
				.anyMatch(error -> error.startsWith("categoryId:"));
		assertThat(TransactionFilterValidator.validate(
				new TransactionFilter(0, 20, null, -5L, null, null, "id", "DESC")))
				.anyMatch(error -> error.startsWith("categoryId:"));
	}

	@Test
	void exactlyFourSortFieldsAreSupported() {
		assertThat(com.expensetracker.dto.TransactionSortField.values())
				.extracting(com.expensetracker.dto.TransactionSortField::parameterName)
				.containsExactly("transactionDate", "amount", "createdAt", "id");
	}

	@ParameterizedTest
	@ValueSource(strings = { "transactionDate", "amount", "createdAt", "id" })
	void approvedSortFieldsAreAccepted(String sortBy) {
		assertThat(TransactionFilterValidator.isValid(
				new TransactionFilter(0, 20, null, null, null, null, sortBy, "DESC"))).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "category", "category.name", "user.id", "password", "TRANSACTIONDATE", "updatedAt" })
	void invalidAndNestedSortFieldsAreRejected(String sortBy) {
		assertThat(TransactionFilterValidator.validate(
				new TransactionFilter(0, 20, null, null, null, null, sortBy, "DESC")))
				.anyMatch(error -> error.startsWith("sortBy:"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "ASC", "DESC" })
	void approvedSortDirectionsAreAccepted(String direction) {
		assertThat(TransactionFilterValidator.isValid(
				new TransactionFilter(0, 20, null, null, null, null, "id", direction))).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "asc", "desc", "UP", "" })
	void invalidSortDirectionsAreRejected(String direction) {
		assertThat(TransactionFilterValidator.validate(
				new TransactionFilter(0, 20, null, null, null, null, "id", direction)))
				.anyMatch(error -> error.startsWith("sortDirection:"));
	}

	@Test
	void offsetAtIntegerMaxValueIsAcceptedAndAboveIsRejected() {
		int size = 1;
		int maxPage = Integer.MAX_VALUE;
		TransactionFilter accepted = new TransactionFilter(maxPage, size, null, null, null, null, "id", "ASC");
		assertThat(TransactionFilterValidator.offset(accepted)).isEqualTo(Integer.MAX_VALUE);
		assertThat(TransactionFilterValidator.isValid(accepted)).isTrue();

		TransactionFilter rejected = new TransactionFilter(Integer.MAX_VALUE, 2, null, null, null, null, "id", "ASC");
		assertThat(TransactionFilterValidator.offset(rejected)).isEqualTo(Integer.MAX_VALUE * 2L);
		assertThat(TransactionFilterValidator.validate(rejected))
				.anyMatch(error -> error.contains("offset"));
	}

	@Test
	void unsupportedFilterDatesAreRejected() {
		assertThat(TransactionFilterValidator.validate(
				filterWithDates(LocalDate.of(999, 12, 31), LocalDate.of(2026, 12, 21))))
				.anyMatch(error -> error.startsWith("startDate:"));
	}

	private static TransactionFilter filterWithDates(LocalDate startDate, LocalDate endDate) {
		return new TransactionFilter(0, 20, null, null, startDate, endDate, "transactionDate", "DESC");
	}

}
