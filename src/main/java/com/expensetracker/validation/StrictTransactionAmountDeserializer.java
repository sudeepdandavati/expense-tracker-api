package com.expensetracker.validation;

import java.math.BigDecimal;
import java.util.regex.Pattern;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * Accepts only ordinary JSON numeric tokens for a transaction amount.
 * The original token text is inspected before {@link BigDecimal} conversion.
 * Numeric strings, booleans, arrays, objects, scientific notation, and more
 * than two fractional digits are rejected. JSON null stays null so
 * {@code @NotNull} can report the field. Range checks remain Bean Validation.
 */
public class StrictTransactionAmountDeserializer extends ValueDeserializer<BigDecimal> {

	public static final String MESSAGE = "Transaction amount must be a JSON number with at most two decimal places";

	private static final Pattern ORDINARY_DECIMAL = Pattern.compile("^(0|[1-9][0-9]{0,12})(\\.[0-9]{1,2})?$");

	@Override
	public BigDecimal deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
		JsonToken token = parser.currentToken();
		if (token == JsonToken.VALUE_NULL) {
			return null;
		}
		if (token != JsonToken.VALUE_NUMBER_INT && token != JsonToken.VALUE_NUMBER_FLOAT) {
			throw DatabindException.from(parser, MESSAGE);
		}
		String text = parser.getString();
		if (text == null || !ORDINARY_DECIMAL.matcher(text).matches()) {
			throw DatabindException.from(parser, MESSAGE);
		}
		return new BigDecimal(text);
	}

}
