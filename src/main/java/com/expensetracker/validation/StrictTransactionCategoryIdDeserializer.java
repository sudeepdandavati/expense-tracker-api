package com.expensetracker.validation;

import java.math.BigInteger;
import java.util.regex.Pattern;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * Accepts only ordinary JSON integer tokens for a transaction category id.
 * Decimal, scientific, string, boolean, array, and object tokens are rejected.
 * Values outside {@code 1..Long.MAX_VALUE} are rejected without truncation.
 * JSON null stays null so {@code @NotNull} can report the field.
 */
public class StrictTransactionCategoryIdDeserializer extends ValueDeserializer<Long> {

	public static final String MESSAGE = "Transaction category id must be a positive JSON integer";

	private static final Pattern POSITIVE_INTEGER = Pattern.compile("^[1-9][0-9]*$");

	private static final BigInteger MAX_LONG = BigInteger.valueOf(Long.MAX_VALUE);

	@Override
	public Long deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
		JsonToken token = parser.currentToken();
		if (token == JsonToken.VALUE_NULL) {
			return null;
		}
		if (token != JsonToken.VALUE_NUMBER_INT) {
			throw DatabindException.from(parser, MESSAGE);
		}
		String text = parser.getString();
		if (text == null || !POSITIVE_INTEGER.matcher(text).matches()) {
			throw DatabindException.from(parser, MESSAGE);
		}
		BigInteger value = new BigInteger(text);
		if (value.compareTo(MAX_LONG) > 0) {
			throw DatabindException.from(parser, MESSAGE);
		}
		return value.longValue();
	}

}
