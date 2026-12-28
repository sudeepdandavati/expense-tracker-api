package com.expensetracker.validation;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * Accepts only JSON string tokens for a transaction description.
 * Numbers, booleans, arrays, and objects are rejected without converting
 * them to text. JSON null stays null so normalization and Bean Validation
 * keep their existing optional-description behaviour.
 */
public class StrictTransactionDescriptionDeserializer extends ValueDeserializer<String> {

	public static final String MESSAGE = "Transaction description must be a JSON string";

	@Override
	public String deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
		JsonToken token = parser.currentToken();
		if (token == JsonToken.VALUE_NULL) {
			return null;
		}
		if (token != JsonToken.VALUE_STRING) {
			throw DatabindException.from(parser, MESSAGE);
		}
		return parser.getString();
	}

}
