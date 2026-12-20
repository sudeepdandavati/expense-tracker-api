package com.expensetracker.util;

/**
 * Trims category text before validation and persistence.
 *
 * <p>Surrounding code points are removed when
 * {@link Character#isWhitespace(int)} or {@link Character#isSpaceChar(int)} is
 * true. That includes ordinary spaces, tabs, line breaks, and Unicode spaces
 * such as non-breaking, figure, narrow no-break, and ideographic spaces.
 * Format characters such as U+200B and U+FEFF are left in place. This class
 * does not lowercase, collapse internal whitespace, apply NFC or NFKC,
 * truncate, or replace invalid values. Broader invisible-character and
 * confusable-character policies are outside this normalizer.
 */
public final class CategoryTextNormalizer {

	private CategoryTextNormalizer() {
	}

	public static String normalizeName(String name) {
		if (name == null) {
			return null;
		}
		return stripEdges(name);
	}

	public static String normalizeDescription(String description) {
		if (description == null) {
			return null;
		}
		String stripped = stripEdges(description);
		if (stripped.isEmpty()) {
			return null;
		}
		return stripped;
	}

	private static String stripEdges(String value) {
		int start = 0;
		int end = value.length();
		while (start < end) {
			int codePoint = value.codePointAt(start);
			if (!isRemovable(codePoint)) {
				break;
			}
			start += Character.charCount(codePoint);
		}
		while (end > start) {
			int codePoint = value.codePointBefore(end);
			if (!isRemovable(codePoint)) {
				break;
			}
			end -= Character.charCount(codePoint);
		}
		return value.substring(start, end);
	}

	private static boolean isRemovable(int codePoint) {
		return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
	}

}
