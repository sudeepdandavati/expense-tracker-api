package com.expensetracker.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.exception.InvalidTransactionFilterException;

class TransactionHttpQueryParserTest {

	@Test
	void absentParametersRemainNullSoDefaultsCanApply() {
		TransactionFilter filter = TransactionHttpQueryParser.parse(new MockHttpServletRequest());

		assertThat(filter.page()).isNull();
		assertThat(filter.size()).isNull();
		assertThat(filter.type()).isNull();
		assertThat(filter.categoryId()).isNull();
		assertThat(filter.startDate()).isNull();
		assertThat(filter.endDate()).isNull();
		assertThat(filter.sortBy()).isNull();
		assertThat(filter.sortDirection()).isNull();
	}

	@Test
	void canonicalValuesAreParsedWithoutUnknownParameterRejection() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addParameter("page", "1");
		request.addParameter("size", "10");
		request.addParameter("type", "EXPENSE");
		request.addParameter("categoryId", "15");
		request.addParameter("startDate", "2026-12-10");
		request.addParameter("endDate", "9999-12-31");
		request.addParameter("sortBy", "createdAt");
		request.addParameter("sortDirection", "ASC");
		request.addParameter("userId", "99");

		TransactionFilter filter = TransactionHttpQueryParser.parse(request);

		assertThat(filter.page()).isEqualTo(1);
		assertThat(filter.size()).isEqualTo(10);
		assertThat(filter.type()).isEqualTo(TransactionType.EXPENSE);
		assertThat(filter.categoryId()).isEqualTo(15L);
		assertThat(filter.startDate()).isEqualTo(LocalDate.of(2026, 12, 10));
		assertThat(filter.endDate()).isEqualTo(LocalDate.of(9999, 12, 31));
		assertThat(filter.sortBy()).isEqualTo("createdAt");
		assertThat(filter.sortDirection()).isEqualTo("ASC");
	}

	@Test
	void repeatedBlankWhitespaceAndMalformedValuesAreRejected() {
		assertRejected(request -> request.addParameter("page", "0", "0"));
		assertRejected(request -> request.addParameter("size", ""));
		assertRejected(request -> request.addParameter("type", " EXPENSE"));
		assertRejected(request -> request.addParameter("categoryId", "01"));
		assertRejected(request -> request.addParameter("startDate", "2026-1-01"));
		assertRejected(request -> request.addParameter("endDate", "2026-02-30"));
		assertRejected(request -> request.addParameter("sortBy", " amount"));
		assertRejected(request -> request.addParameter("sortDirection", "desc"));
		assertRejected(request -> request.addParameter("page", "+1"));
		assertRejected(request -> request.addParameter("size", "1.5"));
		assertRejected(request -> request.addParameter("page", "1e2"));
		assertRejected(request -> request.addParameter("page", "2147483648"));
		assertRejected(request -> request.addParameter("sortBy", "updatedAt"));
	}

	@Test
	void updatedAtSortFieldIsRejectedBySemanticValidation() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addParameter("sortBy", "updatedAt");

		assertThatThrownBy(() -> TransactionHttpQueryParser.parse(request))
				.isInstanceOf(InvalidTransactionFilterException.class)
				.hasMessage(InvalidTransactionFilterException.MESSAGE)
				.satisfies(exception -> assertThat(((InvalidTransactionFilterException) exception).errors())
						.anyMatch(error -> error.startsWith("sortBy:")));
	}

	private static void assertRejected(java.util.function.Consumer<MockHttpServletRequest> customizer) {
		MockHttpServletRequest request = new MockHttpServletRequest();
		customizer.accept(request);
		assertThatThrownBy(() -> TransactionHttpQueryParser.parse(request))
				.isInstanceOf(InvalidTransactionFilterException.class)
				.hasMessage(InvalidTransactionFilterException.MESSAGE);
	}

}
