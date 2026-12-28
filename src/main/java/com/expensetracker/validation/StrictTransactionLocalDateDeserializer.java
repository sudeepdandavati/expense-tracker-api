package com.expensetracker.validation;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.regex.Pattern;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * Accepts only exact {@code yyyy-MM-dd} JSON strings for a transaction date.
 * Parsing uses {@link ResolverStyle#STRICT} and proleptic-year pattern
 * {@code uuuu-MM-dd}. Dates before {@code 1000-01-01} are rejected here.
 * Future-date rejection is a separate Clock-based business rule.
 */
public class StrictTransactionLocalDateDeserializer extends ValueDeserializer<LocalDate> {

	public static final String MESSAGE = "Transaction date must be an ISO date in yyyy-MM-dd format";

	private static final Pattern LEXICAL_DATE = Pattern.compile("^[0-9]{4}-[0-9]{2}-[0-9]{2}$");

	private static final DateTimeFormatter STRICT_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd")
			.withResolverStyle(ResolverStyle.STRICT);

	@Override
	public LocalDate deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
		JsonToken token = parser.currentToken();
		if (token == JsonToken.VALUE_NULL) {
			return null;
		}
		if (token != JsonToken.VALUE_STRING) {
			throw DatabindException.from(parser, MESSAGE);
		}
		String value = parser.getString();
		if (value == null || !LEXICAL_DATE.matcher(value).matches()) {
			throw DatabindException.from(parser, MESSAGE);
		}
		try {
			LocalDate date = LocalDate.parse(value, STRICT_DATE);
			if (date.isBefore(TransactionDateRules.EARLIEST_DATE)) {
				throw DatabindException.from(parser, MESSAGE);
			}
			return date;
		}
		catch (DateTimeParseException exception) {
			throw DatabindException.from(parser, MESSAGE);
		}
	}

}
