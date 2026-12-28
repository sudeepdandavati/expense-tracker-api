package com.expensetracker.validation;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.exception.InvalidTransactionFilterException;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Parses raw transaction list query parameters before typed filter validation.
 *
 * <p>This parser distinguishes absence from an explicit empty value, rejects
 * repeated, blank, whitespace-padded, malformed, and overflowing values, and
 * then delegates semantic checks to {@link TransactionFilterValidator}. Unknown
 * query parameters are ignored, matching the category list convention.
 */
public final class TransactionHttpQueryParser {

	private static final Pattern CANONICAL_NONNEGATIVE_INT = Pattern.compile("0|[1-9][0-9]*");

	private static final Pattern CANONICAL_POSITIVE_INT = Pattern.compile("[1-9][0-9]*");

	private static final Pattern CANONICAL_POSITIVE_LONG = Pattern.compile("[1-9][0-9]{0,18}");

	private static final Pattern LEXICAL_DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

	private static final DateTimeFormatter STRICT_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd")
			.withResolverStyle(ResolverStyle.STRICT);

	private TransactionHttpQueryParser() {
	}

	public static TransactionFilter parse(HttpServletRequest request) {
		List<String> errors = new ArrayList<>();
		Integer page = parseInteger(request, "page", CANONICAL_NONNEGATIVE_INT, errors);
		Integer size = parseInteger(request, "size", CANONICAL_POSITIVE_INT, errors);
		TransactionType type = parseType(request, errors);
		Long categoryId = parseCategoryId(request, errors);
		LocalDate startDate = parseDate(request, "startDate", errors);
		LocalDate endDate = parseDate(request, "endDate", errors);
		String sortBy = parseToken(request, "sortBy", errors);
		String sortDirection = parseToken(request, "sortDirection", errors);
		if (!errors.isEmpty()) {
			throw new InvalidTransactionFilterException(errors);
		}

		TransactionFilter filter = new TransactionFilter(page, size, type, categoryId, startDate, endDate, sortBy,
				sortDirection);
		List<String> semanticErrors = TransactionFilterValidator.validate(filter);
		if (!semanticErrors.isEmpty()) {
			throw new InvalidTransactionFilterException(semanticErrors);
		}
		return filter;
	}

	private static Integer parseInteger(HttpServletRequest request, String name, Pattern pattern, List<String> errors) {
		String value = singleValue(request, name, errors);
		if (value == null) {
			return null;
		}
		if (!pattern.matcher(value).matches()) {
			errors.add(name + ": Transaction " + name + " is invalid");
			return null;
		}
		try {
			long parsed = Long.parseLong(value);
			if (parsed > Integer.MAX_VALUE) {
				errors.add(name + ": Transaction " + name + " is invalid");
				return null;
			}
			return (int) parsed;
		}
		catch (NumberFormatException exception) {
			errors.add(name + ": Transaction " + name + " is invalid");
			return null;
		}
	}

	private static TransactionType parseType(HttpServletRequest request, List<String> errors) {
		String value = singleValue(request, "type", errors);
		if (value == null) {
			return null;
		}
		if ("INCOME".equals(value) || "EXPENSE".equals(value)) {
			return TransactionType.valueOf(value);
		}
		errors.add("type: Transaction type filter is invalid");
		return null;
	}

	private static Long parseCategoryId(HttpServletRequest request, List<String> errors) {
		String value = singleValue(request, "categoryId", errors);
		if (value == null) {
			return null;
		}
		if (!CANONICAL_POSITIVE_LONG.matcher(value).matches()) {
			errors.add("categoryId: Transaction category id is invalid");
			return null;
		}
		try {
			return Long.parseLong(value);
		}
		catch (NumberFormatException exception) {
			errors.add("categoryId: Transaction category id is invalid");
			return null;
		}
	}

	private static LocalDate parseDate(HttpServletRequest request, String name, List<String> errors) {
		String value = singleValue(request, name, errors);
		if (value == null) {
			return null;
		}
		if (!LEXICAL_DATE.matcher(value).matches()) {
			errors.add(name + ": Transaction " + name + " is invalid");
			return null;
		}
		try {
			return LocalDate.parse(value, STRICT_DATE);
		}
		catch (DateTimeParseException exception) {
			errors.add(name + ": Transaction " + name + " is invalid");
			return null;
		}
	}

	private static String parseToken(HttpServletRequest request, String name, List<String> errors) {
		return singleValue(request, name, errors);
	}

	private static String singleValue(HttpServletRequest request, String name, List<String> errors) {
		String[] values = request.getParameterValues(name);
		if (values == null) {
			return null;
		}
		if (values.length != 1) {
			errors.add(name + ": Transaction query parameter must be supplied once");
			return null;
		}
		String value = values[0];
		if (value == null || value.isEmpty() || containsWhitespace(value)) {
			errors.add(name + ": Transaction query parameter is invalid");
			return null;
		}
		return value;
	}

	private static boolean containsWhitespace(String value) {
		for (int index = 0; index < value.length(); index++) {
			if (Character.isWhitespace(value.charAt(index))) {
				return true;
			}
		}
		return false;
	}

}
