package com.expensetracker.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import com.expensetracker.dto.response.TransactionPageResponse;
import com.expensetracker.dto.response.TransactionResponse;
import com.expensetracker.entity.TransactionType;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class TransactionResponseSerializationTest {

	private static final JsonMapper MAPPER = JsonMapper.builder().findAndAddModules().build();

	@Test
	void responseContainsExactlyTheApprovedPublicProperties() {
		assertThat(TransactionResponse.class.getRecordComponents())
				.extracting(RecordComponent::getName)
				.containsExactly("id", "amount", "type", "description", "transactionDate", "categoryId",
						"categoryName", "createdAt", "updatedAt");
	}

	@Test
	void responseSerializesPrecisionDatesEnumsAndTimestamps() throws Exception {
		TransactionResponse response = sample(new BigDecimal("9999999999999.99"), "Lunch");

		String json = MAPPER.writeValueAsString(response);
		JsonNode node = MAPPER.readTree(json);

		assertThat(node.propertyNames()).containsExactlyInAnyOrder("id", "amount", "type", "description",
				"transactionDate", "categoryId", "categoryName", "createdAt", "updatedAt");
		assertThat(node.get("amount").decimalValue()).isEqualByComparingTo("9999999999999.99");
		assertThat(node.get("amount").isNumber()).isTrue();
		assertThat(node.get("type").asString()).isEqualTo("EXPENSE");
		assertThat(node.get("transactionDate").asString()).isEqualTo("2026-12-21");
		assertThat(node.get("createdAt").asString()).isEqualTo("2026-12-21T10:15:30");
		assertThat(node.get("updatedAt").asString()).isEqualTo("2026-12-21T11:00:00");
		assertThat(json).doesNotContain("userId");
		assertThat(json).doesNotContain("password");
		assertThat(json).doesNotContain("hibernate");
		assertThat(node.get("categoryId").asLong()).isEqualTo(4L);
		assertThat(node.get("categoryName").asString()).isEqualTo("Food");
	}

	@Test
	void nullDescriptionFollowsExistingNullableResponseConvention() throws Exception {
		TransactionResponse response = sample(new BigDecimal("1.00"), null);
		JsonNode node = MAPPER.readTree(MAPPER.writeValueAsString(response));

		assertThat(response.description()).isNull();
		assertThat(node.has("description")).isTrue();
		assertThat(node.get("description").isNull()).isTrue();
	}

	@Test
	void pageResponseContainsExactlyTheApprovedPublicProperties() {
		assertThat(TransactionPageResponse.class.getRecordComponents())
				.extracting(RecordComponent::getName)
				.containsExactly("content", "page", "size", "totalElements", "totalPages", "first", "last");
	}

	@Test
	void emptyPageSerializesContentAsEmptyArray() throws Exception {
		TransactionPageResponse page = TransactionPageResponse.empty(0, 20);
		JsonNode node = MAPPER.readTree(MAPPER.writeValueAsString(page));

		assertEmptyPage(page, node, 0, 20, true, true);
		assertThat(MAPPER.writeValueAsString(page)).doesNotContain("pageable");
		assertThat(MAPPER.writeValueAsString(page)).doesNotContain("sort");
	}

	@Test
	void emptyNonzeroPageDoesNotClaimToBeFirst() throws Exception {
		TransactionPageResponse page = TransactionPageResponse.empty(3, 20);
		JsonNode node = MAPPER.readTree(MAPPER.writeValueAsString(page));

		assertEmptyPage(page, node, 3, 20, false, true);
	}

	@Test
	void nonemptyPageAndLargeTotalElementsArePreserved() throws Exception {
		TransactionResponse item = sample(new BigDecimal("250.50"), "Lunch");
		TransactionPageResponse page = new TransactionPageResponse(List.of(item), 2, 20, 3_000_000_000L, 150_000_000,
				false, false);
		JsonNode node = MAPPER.readTree(MAPPER.writeValueAsString(page));

		assertThat(node.get("content")).hasSize(1);
		assertThat(node.get("content").get(0).get("amount").decimalValue()).isEqualByComparingTo("250.50");
		assertThat(node.get("totalElements").asLong()).isEqualTo(3_000_000_000L);
		assertThat(node.get("page").asInt()).isEqualTo(2);
		assertThat(node.get("first").asBoolean()).isFalse();
	}

	@Test
	void nullContentBecomesEmptyList() {
		TransactionPageResponse page = new TransactionPageResponse(null, 5, 20, 0L, 0, false, true);

		assertThat(page.content()).isEmpty();
	}

	@Test
	void pageFactoryCopiesMetadataWithoutExposingSpringDataTypes() {
		TransactionResponse item = sample(new BigDecimal("10.00"), null);
		PageImpl<TransactionResponse> springPage = new PageImpl<>(List.of(item), PageRequest.of(1, 20), 41);

		TransactionPageResponse response = TransactionPageResponse.from(springPage);

		assertThat(response.content()).containsExactly(item);
		assertThat(response.page()).isEqualTo(1);
		assertThat(response.size()).isEqualTo(20);
		assertThat(response.totalElements()).isEqualTo(41L);
		assertThat(response.totalPages()).isEqualTo(3);
		assertThat(response.first()).isFalse();
		assertThat(response.last()).isFalse();
	}

	private static void assertEmptyPage(TransactionPageResponse page, JsonNode node, int pageNumber, int size,
			boolean first, boolean last) {
		assertThat(page.content()).isEmpty();
		assertThat(node.get("content").isArray()).isTrue();
		assertThat(node.get("content")).isEmpty();
		assertThat(node.get("page").asInt()).isEqualTo(pageNumber);
		assertThat(node.get("size").asInt()).isEqualTo(size);
		assertThat(node.get("totalElements").asLong()).isZero();
		assertThat(node.get("totalPages").asInt()).isZero();
		assertThat(node.get("first").asBoolean()).isEqualTo(first);
		assertThat(node.get("last").asBoolean()).isEqualTo(last);
		assertThat(node.propertyNames()).containsExactlyInAnyOrder("content", "page", "size", "totalElements",
				"totalPages", "first", "last");
	}

	private static TransactionResponse sample(BigDecimal amount, String description) {
		return new TransactionResponse(
				11L,
				amount,
				TransactionType.EXPENSE,
				description,
				LocalDate.of(2026, 12, 21),
				4L,
				"Food",
				LocalDateTime.of(2026, 12, 21, 10, 15, 30),
				LocalDateTime.of(2026, 12, 21, 11, 0, 0));
	}

}
