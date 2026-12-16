package com.expensetracker.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EmailNormalizerTest {

	@Test
	void normalize_trimsWhitespaceAndLowercases() {
		assertThat(EmailNormalizer.normalize("  User@Example.COM  ")).isEqualTo("user@example.com");
	}

	@Test
	void normalize_preservesValidLocalPart() {
		assertThat(EmailNormalizer.normalize("First.Last+Tag@Domain.co")).isEqualTo("first.last+tag@domain.co");
	}

	@Test
	void normalize_returnsNullForNullInput() {
		assertThat(EmailNormalizer.normalize(null)).isNull();
	}

}