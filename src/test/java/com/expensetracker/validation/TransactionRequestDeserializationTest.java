package com.expensetracker.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.expensetracker.dto.request.TransactionRequest;
import com.expensetracker.entity.TransactionType;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.json.JsonMapper;

class TransactionRequestDeserializationTest {

	private static final JsonMapper MAPPER = JsonMapper.builder().findAndAddModules().build();

	private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC);

	private static final TransactionRequestValidator REQUEST_VALIDATOR = new TransactionRequestValidator(VALIDATOR,
			CLOCK);

	@ParameterizedTest
	@MethodSource("validAmounts")
	void validMonetaryTokensDeserializeToExactBigDecimal(String amountJson, String expected, int scale)
			throws Exception {
		TransactionRequest request = read(validJson(amountJson));

		assertThat(request.amount()).isEqualByComparingTo(expected);
		assertThat(request.amount()).isEqualTo(new BigDecimal(expected));
		assertThat(request.amount().scale()).isEqualTo(scale);
		assertThat(REQUEST_VALIDATOR.isValid(request)).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"-0.01",
			"-100",
			"0.001",
			"10.123",
			"10.500",
			"10000000000000",
			"9999999999999.999",
			"1e3",
			"1E3",
			"1e-2",
			"1.00e0",
			"\"100\"",
			"true",
			"false",
			"[]",
			"{}"
	})
	void invalidMonetaryTokensFailMapping(String amountJson) {
		assertThatThrownBy(() -> read(validJson(amountJson)))
				.isInstanceOf(DatabindException.class)
				.hasMessageContaining(StrictTransactionAmountDeserializer.MESSAGE)
				.hasMessageNotContaining(amountJson.replace("\"", ""));
	}

	@Test
	void missingAndNullAmountStayNullForBeanValidation() throws Exception {
		TransactionRequest missing = read(
				"{\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-21\",\"categoryId\":1}");
		TransactionRequest explicitNull = read(validJson("null"));

		assertThat(missing.amount()).isNull();
		assertThat(explicitNull.amount()).isNull();
		assertThat(REQUEST_VALIDATOR.validate(missing)).anyMatch(error -> error.startsWith("amount:"));
		assertThat(REQUEST_VALIDATOR.validate(explicitNull)).anyMatch(error -> error.startsWith("amount:"));
	}

	@Test
	void zeroAmountDeserializesThenFailsRangeValidation() throws Exception {
		TransactionRequest zero = read(validJson("0"));
		TransactionRequest zeroScale = read(validJson("0.00"));

		assertThat(zero.amount()).isEqualByComparingTo("0");
		assertThat(zeroScale.amount()).isEqualByComparingTo("0.00");
		assertThat(REQUEST_VALIDATOR.isValid(zero)).isFalse();
		assertThat(REQUEST_VALIDATOR.isValid(zeroScale)).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = { "INCOME", "EXPENSE" })
	void exactTransactionTypesDeserialize(String type) throws Exception {
		TransactionRequest request = read(validJson("250.50").replace("\"EXPENSE\"", "\"" + type + "\""));

		assertThat(request.type()).isEqualTo(TransactionType.valueOf(type));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"\"income\"",
			"\"expense\"",
			"\"Income\"",
			"\"Expense\"",
			"\"TRANSFER\"",
			"\"REFUND\"",
			"\"\"",
			"\"   \"",
			"\" INCOME \"",
			"\"EXPENSE \"",
			"0",
			"1",
			"true",
			"false",
			"[]",
			"{}"
	})
	void invalidTransactionTypeTokensFailMapping(String typeJson) {
		String json = "{\"amount\":250.50,\"type\":" + typeJson
				+ ",\"transactionDate\":\"2026-12-21\",\"categoryId\":1}";
		assertThatThrownBy(() -> read(json))
				.isInstanceOf(DatabindException.class)
				.hasMessageContaining(StrictTransactionTypeNameDeserializer.MESSAGE);
	}

	@Test
	void missingAndNullTypeStayNullForBeanValidation() throws Exception {
		TransactionRequest missing = read(
				"{\"amount\":250.50,\"transactionDate\":\"2026-12-21\",\"categoryId\":1}");
		TransactionRequest explicitNull = read(
				"{\"amount\":250.50,\"type\":null,\"transactionDate\":\"2026-12-21\",\"categoryId\":1}");

		assertThat(missing.type()).isNull();
		assertThat(explicitNull.type()).isNull();
		assertThat(REQUEST_VALIDATOR.validate(missing)).anyMatch(error -> error.startsWith("type:"));
		assertThat(REQUEST_VALIDATOR.validate(explicitNull)).anyMatch(error -> error.startsWith("type:"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "1000-01-01", "2024-02-29", "2026-12-20", "2026-12-21" })
	void validStoredDatesDeserialize(String date) throws Exception {
		TransactionRequest request = read(validJson("250.50").replace("2026-12-21", date));

		assertThat(request.transactionDate()).isEqualTo(LocalDate.parse(date));
		assertThat(REQUEST_VALIDATOR.isValid(request)).isTrue();
	}

	@Test
	void tomorrowDeserializesThenFailsUtcFutureDateValidation() throws Exception {
		TransactionRequest request = read(validJson("250.50").replace("2026-12-21", "2026-12-22"));

		assertThat(request.transactionDate()).isEqualTo(LocalDate.of(2026, 12, 22));
		assertThat(REQUEST_VALIDATOR.validate(request))
				.contains("transactionDate: " + TransactionRequestValidator.FUTURE_DATE_MESSAGE);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"\"0999-12-31\"",
			"\"0000-01-01\"",
			"\"2025-02-29\"",
			"\"2026-00-10\"",
			"\"2026-13-01\"",
			"\"2026-12-00\"",
			"\"2026-04-31\"",
			"\"2026-1-01\"",
			"\"2026-12-21T00:00:00\"",
			"\"2026-12-21Z\"",
			"\"2026-12-21+00:00\"",
			"\" 2026-12-21\"",
			"\"2026-12-21 \"",
			"20261221",
			"true",
			"[]",
			"{}"
	})
	void invalidDateTokensFailMapping(String dateJson) {
		String json = "{\"amount\":250.50,\"type\":\"EXPENSE\",\"transactionDate\":" + dateJson
				+ ",\"categoryId\":1}";
		assertThatThrownBy(() -> read(json))
				.isInstanceOf(DatabindException.class)
				.hasMessageContaining(StrictTransactionLocalDateDeserializer.MESSAGE);
	}

	@Test
	void missingAndNullDateStayNullForBeanValidation() throws Exception {
		TransactionRequest missing = read("{\"amount\":250.50,\"type\":\"EXPENSE\",\"categoryId\":1}");
		TransactionRequest explicitNull = read(
				"{\"amount\":250.50,\"type\":\"EXPENSE\",\"transactionDate\":null,\"categoryId\":1}");

		assertThat(missing.transactionDate()).isNull();
		assertThat(explicitNull.transactionDate()).isNull();
		assertThat(REQUEST_VALIDATOR.validate(missing)).anyMatch(error -> error.startsWith("transactionDate:"));
		assertThat(REQUEST_VALIDATOR.validate(explicitNull)).anyMatch(error -> error.startsWith("transactionDate:"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "1", "9223372036854775807" })
	void validCategoryIdsDeserialize(String categoryId) throws Exception {
		TransactionRequest request = read(validJson("250.50").replace("\"categoryId\":1", "\"categoryId\":" + categoryId));

		assertThat(request.categoryId()).isEqualTo(Long.parseLong(categoryId));
		assertThat(REQUEST_VALIDATOR.isValid(request)).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"0",
			"-1",
			"9223372036854775808",
			"1.0",
			"1e0",
			"\"1\"",
			"true",
			"[]",
			"{}"
	})
	void invalidCategoryIdTokensFailMapping(String categoryIdJson) {
		String json = "{\"amount\":250.50,\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-21\",\"categoryId\":"
				+ categoryIdJson + "}";
		assertThatThrownBy(() -> read(json))
				.isInstanceOf(DatabindException.class)
				.hasMessageContaining(StrictTransactionCategoryIdDeserializer.MESSAGE);
	}

	@Test
	void missingAndNullCategoryIdStayNullForBeanValidation() throws Exception {
		TransactionRequest missing = read(
				"{\"amount\":250.50,\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-21\"}");
		TransactionRequest explicitNull = read(
				"{\"amount\":250.50,\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-21\",\"categoryId\":null}");

		assertThat(missing.categoryId()).isNull();
		assertThat(explicitNull.categoryId()).isNull();
		assertThat(REQUEST_VALIDATOR.validate(missing)).anyMatch(error -> error.startsWith("categoryId:"));
		assertThat(REQUEST_VALIDATOR.validate(explicitNull)).anyMatch(error -> error.startsWith("categoryId:"));
	}

	@Test
	void omittedAndNullDescriptionRemainNull() throws Exception {
		TransactionRequest omitted = read(validJson("250.50"));
		TransactionRequest explicitNull = read(
				"{\"amount\":250.50,\"type\":\"EXPENSE\",\"description\":null,\"transactionDate\":\"2026-12-21\",\"categoryId\":1}");

		assertThat(omitted.description()).isNull();
		assertThat(explicitNull.description()).isNull();
		assertThat(REQUEST_VALIDATOR.isValid(omitted)).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "1", "true", "[]", "{}" })
	void nonStringDescriptionTokensFailMapping(String descriptionJson) {
		String json = "{\"amount\":250.50,\"type\":\"EXPENSE\",\"description\":" + descriptionJson
				+ ",\"transactionDate\":\"2026-12-21\",\"categoryId\":1}";
		assertThatThrownBy(() -> read(json))
				.isInstanceOf(DatabindException.class)
				.hasMessageContaining(StrictTransactionDescriptionDeserializer.MESSAGE);
	}

	@Test
	void jsonDeserializationNormalizesDescription() throws Exception {
		TransactionRequest request = read(
				"{\"amount\":250.50,\"type\":\"EXPENSE\",\"description\":\"\\u00A0Lunch  out\\u3000\",\"transactionDate\":\"2026-12-21\",\"categoryId\":1}");

		assertThat(request.description()).isEqualTo("Lunch  out");
		assertThat(REQUEST_VALIDATOR.isValid(request)).isTrue();
	}

	@Test
	void unknownOwnershipAndServerManagedFieldsAreNotWritableDtoState() throws Exception {
		TransactionRequest request = read("""
				{"amount":250.50,"type":"EXPENSE","description":"Lunch","transactionDate":"2026-12-21","categoryId":1,
				"id":99,"userId":8,"user":{"id":8},"owner":"other","ownerId":7,"role":"ADMIN",
				"createdAt":"2020-01-01T00:00:00","updatedAt":"2020-01-02T00:00:00","password":"secret"}
				""");

		assertThat(request.amount()).isEqualByComparingTo("250.50");
		assertThat(request.categoryId()).isEqualTo(1L);
		assertThat(TransactionRequest.class.getRecordComponents())
				.extracting(component -> component.getName())
				.containsExactly("amount", "type", "description", "transactionDate", "categoryId");
	}

	private static Stream<Arguments> validAmounts() {
		return Stream.of(
				Arguments.of("0.01", "0.01", 2),
				Arguments.of("1", "1", 0),
				Arguments.of("1.0", "1.0", 1),
				Arguments.of("1.00", "1.00", 2),
				Arguments.of("250.50", "250.50", 2),
				Arguments.of("9999999999999.99", "9999999999999.99", 2));
	}

	private static String validJson(String amountJson) {
		return "{\"amount\":" + amountJson
				+ ",\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-21\",\"categoryId\":1}";
	}

	private static TransactionRequest read(String json) throws Exception {
		return MAPPER.readValue(json, TransactionRequest.class);
	}

}
