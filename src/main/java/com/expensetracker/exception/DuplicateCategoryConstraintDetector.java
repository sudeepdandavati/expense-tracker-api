package com.expensetracker.exception;

import java.sql.SQLException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;

/**
 * Identifies a duplicate-category failure only when the exception chain shows
 * both a unique-key violation and the constraint {@code uk_categories_user_name_type}.
 * Unidentified foreign-key failures stay unrecognized so they are not reported
 * as category conflicts.
 */
public final class DuplicateCategoryConstraintDetector {

	static final String CONSTRAINT_NAME = "uk_categories_user_name_type";

	private static final int MAX_CAUSE_DEPTH = 16;

	private static final Pattern H2_BACKING_INDEX = Pattern.compile(CONSTRAINT_NAME + "_index_\\d+");

	private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9_.`\"\\[\\]]+");

	private DuplicateCategoryConstraintDetector() {
	}

	public static boolean isDuplicateCategoryConstraintViolation(Throwable exception) {
		if (exception == null) {
			return false;
		}
		Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
		Throwable current = exception;
		int depth = 0;
		while (current != null && depth < MAX_CAUSE_DEPTH && seen.add(current)) {
			if (isConfirmed(current)) {
				return true;
			}
			current = current.getCause();
			depth++;
		}
		return false;
	}

	private static boolean isConfirmed(Throwable current) {
		if (current instanceof jakarta.validation.ConstraintViolationException) {
			return false;
		}
		if (current instanceof ConstraintViolationException hibernateViolation) {
			return isConfirmedHibernateViolation(hibernateViolation);
		}
		if (current instanceof SQLException sqlException) {
			return isConfirmedSqlViolation(sqlException);
		}
		return false;
	}

	private static boolean isConfirmedHibernateViolation(ConstraintViolationException violation) {
		ConstraintKind kind = violation.getKind();
		if (kind == ConstraintKind.FOREIGN_KEY || kind == ConstraintKind.NOT_NULL || kind == ConstraintKind.CHECK) {
			return false;
		}
		boolean uniqueEvidence = kind == ConstraintKind.UNIQUE || isUniqueVendorEvidence(violation.getSQLException());
		if (!uniqueEvidence) {
			return false;
		}
		if (isCategoryUniqueIdentity(violation.getConstraintName())) {
			return true;
		}
		return messageIdentifiesCategoryConstraint(violation.getMessage(), violation.getSQLException())
				|| (violation.getSQLException() != null
						&& messageIdentifiesCategoryConstraint(violation.getSQLException().getMessage(),
								violation.getSQLException()));
	}

	private static boolean isConfirmedSqlViolation(SQLException sqlException) {
		return isUniqueVendorEvidence(sqlException)
				&& messageIdentifiesCategoryConstraint(sqlException.getMessage(), sqlException);
	}

	private static boolean isUniqueVendorEvidence(SQLException sqlException) {
		if (sqlException == null) {
			return false;
		}
		if ("23505".equals(sqlException.getSQLState())) {
			return true;
		}
		return sqlException.getErrorCode() == 1062 && "23000".equals(sqlException.getSQLState());
	}

	private static boolean messageIdentifiesCategoryConstraint(String message, SQLException sqlException) {
		if (message == null || sqlException == null || !isUniqueVendorEvidence(sqlException)) {
			return false;
		}
		String normalized = message.toLowerCase(Locale.ROOT);
		if (sqlException.getErrorCode() == 1062) {
			return mysqlQuotedKeyIsCategoryConstraint(message);
		}
		if (normalized.contains("unique index or primary key violation")) {
			return containsCategoryIdentifier(message);
		}
		return false;
	}

	private static boolean mysqlQuotedKeyIsCategoryConstraint(String message) {
		String lower = message.toLowerCase(Locale.ROOT);
		int duplicateAt = lower.indexOf("duplicate entry ");
		int keyAt = lower.indexOf(" for key '", duplicateAt < 0 ? 0 : duplicateAt);
		if (duplicateAt < 0 || keyAt < 0) {
			return false;
		}
		int start = keyAt + " for key '".length();
		int end = message.indexOf('\'', start);
		if (end <= start) {
			return false;
		}
		return isCategoryUniqueIdentity(message.substring(start, end));
	}

	private static boolean containsCategoryIdentifier(String message) {
		Matcher matcher = IDENTIFIER.matcher(message);
		while (matcher.find()) {
			if (isCategoryUniqueIdentity(matcher.group())) {
				return true;
			}
		}
		return false;
	}

	private static boolean isCategoryUniqueIdentity(String rawName) {
		if (rawName == null || rawName.isBlank()) {
			return false;
		}
		String unqualified = lastIdentifier(stripMatchingQuotes(rawName.trim()));
		String normalized = stripMatchingQuotes(unqualified).toLowerCase(Locale.ROOT);
		return CONSTRAINT_NAME.equals(normalized) || H2_BACKING_INDEX.matcher(normalized).matches();
	}

	private static String lastIdentifier(String value) {
		int separator = value.lastIndexOf('.');
		if (separator < 0 || separator == value.length() - 1) {
			return value;
		}
		return value.substring(separator + 1);
	}

	private static String stripMatchingQuotes(String value) {
		String current = value;
		while (current.length() >= 2 && isWrappedQuote(current.charAt(0), current.charAt(current.length() - 1))) {
			current = current.substring(1, current.length() - 1).trim();
		}
		return current;
	}

	private static boolean isWrappedQuote(char start, char end) {
		return (start == '"' && end == '"') || (start == '`' && end == '`') || (start == '[' && end == ']');
	}

}
