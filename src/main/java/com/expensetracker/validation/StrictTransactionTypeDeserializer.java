package com.expensetracker.validation;

import com.expensetracker.entity.TransactionType;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * Accepts only the JSON strings {@code INCOME} and {@code EXPENSE}.
 * Numeric, boolean, array, and object tokens are rejected without converting
 * them to text. JSON null stays null so {@code @NotNull} can report the field.
 */
public class StrictTransactionTypeDeserializer extends ValueDeserializer<TransactionType> {

	public static final String MESSAGE = "Category type must be INCOME or EXPENSE";

	@Override
	public TransactionType deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
		JsonToken token = parser.currentToken();
		if (token == JsonToken.VALUE_NULL) {
			return null;
		}
		if (token != JsonToken.VALUE_STRING) {
			throw DatabindException.from(parser, MESSAGE);
		}
		String value = parser.getString();
		if ("INCOME".equals(value)) {
			return TransactionType.INCOME;
		}
		if ("EXPENSE".equals(value)) {
			return TransactionType.EXPENSE;
		}
		throw DatabindException.from(parser, MESSAGE);
	}

}
