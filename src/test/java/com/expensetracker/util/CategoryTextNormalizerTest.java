package com.expensetracker.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CategoryTextNormalizerTest {

	@ParameterizedTest
	@NullAndEmptySource
	void normalizeName_preservesNullAndEmpty(String name) {
		assertThat(CategoryTextNormalizer.normalizeName(name)).isEqualTo(name);
	}

	@ParameterizedTest
	@ValueSource(strings = { " ", "   ", "\t", "\n", "\r\n", " \t\n " })
	void normalizeName_collapsesWhitespaceOnlyInputToEmpty(String name) {
		assertThat(CategoryTextNormalizer.normalizeName(name)).isEmpty();
	}

	@Test
	void normalizeName_removesLeadingAndTrailingSpacesTabsAndNewlines() {
		assertThat(CategoryTextNormalizer.normalizeName("  Groceries  ")).isEqualTo("Groceries");
		assertThat(CategoryTextNormalizer.normalizeName("\t\nGroceries\r\n")).isEqualTo("Groceries");
	}

	@Test
	void normalizeName_preservesInternalSpacesCapitalizationPunctuationAndUnicode() {
		assertThat(CategoryTextNormalizer.normalizeName("Food Budget")).isEqualTo("Food Budget");
		assertThat(CategoryTextNormalizer.normalizeName("Food  Budget")).isEqualTo("Food  Budget");
		assertThat(CategoryTextNormalizer.normalizeName("  Café & Co.  ")).isEqualTo("Café & Co.");
	}

	@ParameterizedTest
	@ValueSource(strings = { "\u00A0", "\u2007", "\u202F", "\u3000" })
	void normalizeName_removesSurroundingUnicodeSpaces(String space) {
		assertThat(CategoryTextNormalizer.normalizeName(space + "Groceries" + space)).isEqualTo("Groceries");
	}

	@Test
	void normalizeName_removesMixedSurroundingWhitespaceAndEmptiesRecognizedSpaces() {
		assertThat(CategoryTextNormalizer.normalizeName(" \u00A0\tGroceries\u3000\n")).isEqualTo("Groceries");
		assertThat(CategoryTextNormalizer.normalizeName("\u00A0\u00A0")).isEmpty();
		assertThat(CategoryTextNormalizer.normalizeName(" \u00A0\t\u2007\u202F\u3000")).isEmpty();
	}

	@Test
	void normalizeName_preservesInternalContentEmojiAndNonRemovableFormatCharacters() {
		assertThat(CategoryTextNormalizer.normalizeName("Food\u00A0Budget")).isEqualTo("Food\u00A0Budget");
		assertThat(CategoryTextNormalizer.normalizeName("Food  Budget")).isEqualTo("Food  Budget");
		assertThat(CategoryTextNormalizer.normalizeName("\u00A0😀Café\uD840\uDC0B😀\u00A0")).isEqualTo("😀Café\uD840\uDC0B😀");
		assertThat(CategoryTextNormalizer.normalizeName("\u200BFood\u200B")).isEqualTo("\u200BFood\u200B");
		assertThat(CategoryTextNormalizer.normalizeName("\uFEFFFood\uFEFF")).isEqualTo("\uFEFFFood\uFEFF");
		assertThat(Character.isWhitespace('\u200B')).isFalse();
		assertThat(Character.isSpaceChar('\uFEFF')).isFalse();
	}

	@Test
	void normalizeName_doesNotTruncateAndIsIdempotent() {
		String longName = "A".repeat(500);
		assertThat(CategoryTextNormalizer.normalizeName("  " + longName + "  ")).isEqualTo(longName);
		assertThat(CategoryTextNormalizer.normalizeName(longName)).hasSize(500);

		String padded = "  Food  Budget  ";
		String once = CategoryTextNormalizer.normalizeName(padded);
		assertThat(CategoryTextNormalizer.normalizeName(once)).isEqualTo(once);
		assertThat(CategoryTextNormalizer.normalizeName(null)).isNull();
	}

	@Test
	void normalizeDescription_returnsNullForNullEmptyAndRecognizedSpaceOnly() {
		assertThat(CategoryTextNormalizer.normalizeDescription(null)).isNull();
		assertThat(CategoryTextNormalizer.normalizeDescription("")).isNull();
		assertThat(CategoryTextNormalizer.normalizeDescription(" \t\n ")).isNull();
		assertThat(CategoryTextNormalizer.normalizeDescription("\u00A0\u2007\u202F\u3000")).isNull();
		assertThat(CategoryTextNormalizer.normalizeDescription("\u3000Weekly shop\u00A0")).isEqualTo("Weekly shop");
	}

	@Test
	void normalizeDescription_trimsEndsAndPreservesInternalSpacesLineBreaksAndCapitalization() {
		assertThat(CategoryTextNormalizer.normalizeDescription("  Weekly shop  ")).isEqualTo("Weekly shop");
		assertThat(CategoryTextNormalizer.normalizeDescription("Weekly  shop")).isEqualTo("Weekly  shop");
		assertThat(CategoryTextNormalizer.normalizeDescription("  Line one\nLine two  ")).isEqualTo("Line one\nLine two");
		assertThat(CategoryTextNormalizer.normalizeDescription("  Café.  ")).isEqualTo("Café.");
	}

	@Test
	void normalizeDescription_doesNotTruncateAndIsIdempotent() {
		String longDescription = "D".repeat(500);
		assertThat(CategoryTextNormalizer.normalizeDescription("\n" + longDescription + "\n")).isEqualTo(longDescription);
		assertThat(CategoryTextNormalizer.normalizeDescription(longDescription)).hasSize(500);

		String once = CategoryTextNormalizer.normalizeDescription("  Weekly shop  ");
		assertThat(CategoryTextNormalizer.normalizeDescription(once)).isEqualTo(once);
		assertThat(CategoryTextNormalizer.normalizeDescription("\u00A0Weekly shop\u00A0")).isEqualTo("Weekly shop");
		assertThat(CategoryTextNormalizer.normalizeDescription(
				CategoryTextNormalizer.normalizeDescription("\u00A0Weekly shop\u00A0"))).isEqualTo("Weekly shop");
		assertThat(CategoryTextNormalizer.normalizeName(CategoryTextNormalizer.normalizeName("\u3000Groceries\u3000")))
				.isEqualTo("Groceries");
		assertThat(CategoryTextNormalizer.normalizeDescription(CategoryTextNormalizer.normalizeDescription("  "))).isNull();
	}

}
