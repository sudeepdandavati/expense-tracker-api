package com.expensetracker.util;

/**
 * Canonical transaction description normalization.
 *
 * <p>This delegates to {@link CategoryTextNormalizer#normalizeDescription(String)}
 * so transaction descriptions use the same approved Unicode edge-trimming
 * semantics as category descriptions. Category normalization behaviour is
 * unchanged.
 */
public final class TransactionTextNormalizer {

	private TransactionTextNormalizer() {
	}

	public static String normalizeDescription(String description) {
		return CategoryTextNormalizer.normalizeDescription(description);
	}

}
