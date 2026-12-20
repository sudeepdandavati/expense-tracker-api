package com.expensetracker.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.expensetracker.dto.request.CategoryCreateRequest;
import com.expensetracker.dto.request.CategoryUpdateRequest;
import com.expensetracker.dto.request.RegisterRequest;
import com.expensetracker.dto.response.CategoryResponse;
import com.expensetracker.entity.TransactionType;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.json.JsonMapper;

class CategoryRequestDeserializationTest {

	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

	@ParameterizedTest
	@MethodSource("requestKinds")
	void exactEnumNamesDeserialize(RequestKind kind) throws Exception {
		assertThat(read(kind, requestJson("Groceries", "\"INCOME\"", "\"Pay\"")).type()).isEqualTo(TransactionType.INCOME);
		assertThat(read(kind, requestJson("Groceries", "\"EXPENSE\"", "\"Food\"")).type()).isEqualTo(TransactionType.EXPENSE);
	}

	@ParameterizedTest
	@MethodSource("rejectedTypeTokens")
	void invalidTypeTokensFailMapping(RequestKind kind, String typeJson) {
		assertThatThrownBy(() -> read(kind, requestJson("Groceries", typeJson, "null")))
				.isInstanceOf(DatabindException.class)
				.hasMessageContaining(StrictTransactionTypeDeserializer.MESSAGE);
	}

	@ParameterizedTest
	@MethodSource("requestKinds")
	void nullAndMissingTypeStayNullForBeanValidation(RequestKind kind) throws Exception {
		ParsedRequest explicitNull = read(kind, requestJson("Groceries", "null", "null"));
		ParsedRequest missingType = read(kind, "{\"name\":\"Groceries\",\"description\":null}");

		assertThat(explicitNull.type()).isNull();
		assertThat(missingType.type()).isNull();
		assertThat(violations(kind, explicitNull)).anyMatch(violation -> "type".equals(violation));
		assertThat(violations(kind, missingType)).anyMatch(violation -> "type".equals(violation));
	}

	@ParameterizedTest
	@MethodSource("requestKinds")
	void jsonDeserializationNormalizesNameAndDescription(RequestKind kind) throws Exception {
		ParsedRequest request = read(kind,
				"{\"name\":\"\\u00A0Food  Budget\\u3000\",\"type\":\"EXPENSE\",\"description\":\"\\u3000Weekly  shop\\u00A0\"}");

		assertThat(request.name()).isEqualTo("Food  Budget");
		assertThat(request.description()).isEqualTo("Weekly  shop");
		assertThat(request.type()).isEqualTo(TransactionType.EXPENSE);
		assertThat(violations(kind, request)).isEmpty();
	}

	@ParameterizedTest
	@MethodSource("requestKinds")
	void jsonLengthBoundariesUseNormalizedStringLength(RequestKind kind) throws Exception {
		String oneHundred = "N".repeat(100);
		String oneHundredOne = "N".repeat(101);
		ParsedRequest accepted = read(kind,
				"{\"name\":\"\\u00A0" + oneHundred + "\\u00A0\",\"type\":\"EXPENSE\"}");
		ParsedRequest rejected = read(kind,
				"{\"name\":\"\\u3000" + oneHundredOne + "\\u3000\",\"type\":\"EXPENSE\",\"description\":\"\"}");
		ParsedRequest blankDescription = read(kind,
				"{\"name\":\"Groceries\",\"type\":\"INCOME\",\"description\":\"\\u00A0\\u3000\"}");

		assertThat(accepted.name()).hasSize(100);
		assertThat(accepted.description()).isNull();
		assertThat(violations(kind, accepted)).isEmpty();
		assertThat(rejected.name()).hasSize(101);
		assertThat(rejected.description()).isNull();
		assertThat(violations(kind, rejected)).contains("name");
		assertThat(blankDescription.description()).isNull();
		assertThat(violations(kind, blankDescription)).isEmpty();
	}

	@ParameterizedTest
	@MethodSource("rejectedStringTokens")
	void nonStringNameAndDescriptionFailMapping(RequestKind kind, String field, String token) {
		String json = "name".equals(field)
				? "{\"name\":" + token + ",\"type\":\"EXPENSE\",\"description\":\"Shop\"}"
				: "{\"name\":\"Groceries\",\"type\":\"EXPENSE\",\"description\":" + token + "}";
		assertThatThrownBy(() -> read(kind, json))
				.isInstanceOf(DatabindException.class)
				.hasMessageContaining(StrictCategoryStringDeserializer.MESSAGE)
				.hasMessageNotContaining(token);
	}

	@ParameterizedTest
	@MethodSource("requestKinds")
	void numericAndBooleanLookingStringsRemainAccepted(RequestKind kind) throws Exception {
		ParsedRequest request = read(kind, "{\"name\":\"123\",\"type\":\"EXPENSE\",\"description\":\"true\"}");

		assertThat(request.name()).isEqualTo("123");
		assertThat(request.description()).isEqualTo("true");
		assertThat(request.type()).isEqualTo(TransactionType.EXPENSE);
		assertThat(violations(kind, request)).isEmpty();
	}

	@ParameterizedTest
	@MethodSource("requestKinds")
	void nullAndMissingStringsStayDistinctFromValidation(RequestKind kind) throws Exception {
		ParsedRequest nullName = read(kind, "{\"name\":null,\"type\":\"EXPENSE\",\"description\":\"Shop\"}");
		ParsedRequest missingName = read(kind, "{\"type\":\"EXPENSE\",\"description\":\"Shop\"}");
		ParsedRequest nullDescription = read(kind, "{\"name\":\"Groceries\",\"type\":\"EXPENSE\",\"description\":null}");
		ParsedRequest missingDescription = read(kind, "{\"name\":\"Groceries\",\"type\":\"EXPENSE\"}");

		assertThat(nullName.name()).isNull();
		assertThat(missingName.name()).isNull();
		assertThat(violations(kind, nullName)).contains("name");
		assertThat(violations(kind, missingName)).contains("name");
		assertThat(nullDescription.description()).isNull();
		assertThat(missingDescription.description()).isNull();
		assertThat(violations(kind, nullDescription)).isEmpty();
		assertThat(violations(kind, missingDescription)).isEmpty();
	}

	@ParameterizedTest
	@MethodSource("requestKinds")
	void responseEnumNameSerializationIsUnchanged(RequestKind kind) throws Exception {
		CategoryResponse response = new CategoryResponse(1L, "Groceries", kind == RequestKind.CREATE
				? TransactionType.EXPENSE : TransactionType.INCOME, null,
				LocalDateTime.of(2026, 12, 16, 9, 0), LocalDateTime.of(2026, 12, 16, 9, 5));

		String json = MAPPER.writeValueAsString(response);

		assertThat(json).contains("\"name\":\"Groceries\"");
		assertThat(json).contains("\"type\":\"" + response.type().name() + "\"");
		assertThat(json).doesNotContain("userId");
		assertThat(json).doesNotContain("password");
	}

	@ParameterizedTest
	@MethodSource("requestKinds")
	void authenticationRequestsStillUseDefaultRecordDeserialization(RequestKind kind) throws Exception {
		RegisterRequest request = MAPPER.readValue(
				"{\"name\":\"Alice\",\"email\":\"alice@example.com\",\"password\":\"Secret123\"}",
				RegisterRequest.class);

		assertThat(request.name()).isEqualTo("Alice");
		assertThat(request.email()).isEqualTo("alice@example.com");
		assertThat(kind).isNotNull();
	}

	private static Stream<Arguments> requestKinds() {
		return Stream.of(Arguments.of(RequestKind.CREATE), Arguments.of(RequestKind.UPDATE));
	}

	private static Stream<Arguments> rejectedTypeTokens() {
		List<String> tokens = List.of(
				"\"income\"",
				"\"expense\"",
				"\"Income\"",
				"\"Expense\"",
				"\"TRANSFER\"",
				"\"UNKNOWN\"",
				"0",
				"1",
				"2",
				"-1",
				"0.0",
				"1.0",
				"\"0\"",
				"\"1\"",
				"true",
				"false",
				"\"\"",
				"\"   \"",
				"\" INCOME \"",
				"[]",
				"[\"INCOME\"]",
				"{}",
				"{\"value\":\"INCOME\"}");
		return tokens.stream().flatMap(token -> Stream.of(
				Arguments.of(RequestKind.CREATE, token),
				Arguments.of(RequestKind.UPDATE, token)));
	}

	private static Stream<Arguments> rejectedStringTokens() {
		List<String> tokens = List.of(
				"1",
				"1.5",
				"true",
				"false",
				"[]",
				"[\"Shop\"]",
				"{}",
				"{\"value\":\"Shop\"}");
		return tokens.stream().flatMap(token -> Stream.of("name", "description").flatMap(field -> Stream.of(
				Arguments.of(RequestKind.CREATE, field, token),
				Arguments.of(RequestKind.UPDATE, field, token))));
	}

	private static String requestJson(String name, String typeJson, String descriptionJson) {
		return "{\"name\":\"" + name + "\",\"type\":" + typeJson + ",\"description\":" + descriptionJson + "}";
	}

	private static ParsedRequest read(RequestKind kind, String json) throws Exception {
		if (kind == RequestKind.CREATE) {
			CategoryCreateRequest request = MAPPER.readValue(json, CategoryCreateRequest.class);
			return new ParsedRequest(request.name(), request.type(), request.description());
		}
		CategoryUpdateRequest request = MAPPER.readValue(json, CategoryUpdateRequest.class);
		return new ParsedRequest(request.name(), request.type(), request.description());
	}

	private static Set<String> violations(RequestKind kind, ParsedRequest request) {
		if (kind == RequestKind.CREATE) {
			return VALIDATOR.validate(new CategoryCreateRequest(request.name(), request.type(), request.description()))
					.stream()
					.map(violation -> violation.getPropertyPath().toString())
					.collect(java.util.stream.Collectors.toSet());
		}
		return VALIDATOR.validate(new CategoryUpdateRequest(request.name(), request.type(), request.description()))
				.stream()
				.map(violation -> violation.getPropertyPath().toString())
				.collect(java.util.stream.Collectors.toSet());
	}

	private enum RequestKind {
		CREATE,
		UPDATE
	}

	private record ParsedRequest(String name, TransactionType type, String description) {
	}

}
