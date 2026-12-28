package com.expensetracker.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.expensetracker.config.JwtProperties;
import com.expensetracker.entity.Category;
import com.expensetracker.entity.Role;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.User;
import com.expensetracker.repository.CategoryRepository;
import com.expensetracker.repository.TransactionRepository;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.security.JwtService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TransactionApiMockMvcIntegrationTest {

	private static final String PASSWORD = "Password1!";
	private static final LocalDate TX_DATE = LocalDate.of(2026, 12, 16);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private TransactionRepository transactionRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private JwtService jwtService;

	@Autowired
	private JwtProperties jwtProperties;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private TransactionTemplate transactionTemplate;

	private final List<String> emails = new ArrayList<>();

	@BeforeEach
	void setUp() {
		transactionTemplate = new TransactionTemplate(transactionManager);
	}

	@AfterEach
	void deleteFixtures() {
		transactionTemplate.executeWithoutResult(status -> {
			for (String email : emails) {
				userRepository.findByEmail(email).ifPresent(user -> {
					transactionRepository.deleteAll(transactionRepository.findByUserId(user.getId()));
					transactionRepository.flush();
				});
			}
			for (String email : emails) {
				userRepository.findByEmail(email).ifPresent(user -> {
					categoryRepository.deleteAll(categoryRepository.findByUserIdOrderByNameAscIdAsc(user.getId()));
					categoryRepository.flush();
					userRepository.delete(user);
				});
			}
		});
		emails.clear();
	}

	@Test
	void h01ThroughH12_createContractUsesServerOwnedValues() throws Exception {
		String email = registerUser(Role.USER);
		String token = login(email);
		long expenseCategory = createCategory(token, "Food", "EXPENSE");
		long incomeCategory = createCategory(token, "Salary", "INCOME");

		MvcResult expense = json(token, post("/api/transactions").content(txJson("250.50", "EXPENSE", "\"Lunch\"",
				"2026-12-16", expenseCategory)))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", containsString("/api/transactions/")))
				.andReturn();
		JsonNode body = objectMapper.readTree(expense.getResponse().getContentAsString());
		long id = body.get("id").asLong();
		assertThat(expense.getResponse().getHeader("Location")).isEqualTo("/api/transactions/" + id);
		assertThat(body.propertyNames()).containsExactlyInAnyOrder("id", "amount", "type", "description",
				"transactionDate", "categoryId", "categoryName", "createdAt", "updatedAt");
		assertThat(body.get("amount").isNumber()).isTrue();
		assertThat(body.get("amount").decimalValue()).isEqualByComparingTo("250.50");
		assertThat(body.get("categoryId").asLong()).isEqualTo(expenseCategory);
		assertThat(body.get("categoryName").asString()).isEqualTo("Food");
		assertThat(body.get("createdAt").asString()).isNotBlank();
		assertThat(body.get("updatedAt").asString()).isNotBlank();
		assertThat(body.get("description").asString()).isEqualTo("Lunch");

		json(token, post("/api/transactions").content(txJson("1000.00", "INCOME", "null", "2026-12-16", incomeCategory)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.type").value("INCOME"))
				.andExpect(jsonPath("$.description").value(org.hamcrest.Matchers.nullValue()));
		json(token, post("/api/transactions").content(txJson("12.00", "EXPENSE", "\"   \"", "2026-12-16",
				expenseCategory)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.description").value(org.hamcrest.Matchers.nullValue()));
		json(token, post("/api/transactions").content(txJson("0.01", "EXPENSE", "null", "2026-12-16", expenseCategory)))
				.andExpect(status().isCreated());
		json(token, post("/api/transactions").content(txJson("9999999999999.99", "EXPENSE", "null", "2026-12-16",
				expenseCategory)))
				.andExpect(status().isCreated());

		MvcResult first = json(token, post("/api/transactions").content(txJson("18.00", "EXPENSE", "\"Same\"",
				"2026-12-16", expenseCategory))).andExpect(status().isCreated()).andReturn();
		MvcResult second = json(token, post("/api/transactions").content(txJson("18.00", "EXPENSE", "\"Same\"",
				"2026-12-16", expenseCategory))).andExpect(status().isCreated()).andReturn();
		assertThat(objectMapper.readTree(first.getResponse().getContentAsString()).get("id").asLong())
				.isNotEqualTo(objectMapper.readTree(second.getResponse().getContentAsString()).get("id").asLong());

		String override = """
				{"amount":21.00,"type":"EXPENSE","description":"Owned","transactionDate":"2026-12-16","categoryId":%d,"id":999,"userId":9,"ownerId":8,"email":"other@example.com","role":"ADMIN","createdAt":"2000-01-01T00:00:00","updatedAt":"2000-01-01T00:00:00"}
				""".formatted(expenseCategory);
		MvcResult created = json(token, post("/api/transactions").content(override))
				.andExpect(status().isCreated())
				.andReturn();
		JsonNode owned = objectMapper.readTree(created.getResponse().getContentAsString());
		assertThat(owned.get("id").asLong()).isNotEqualTo(999L);
		assertThat(LocalDateTime.parse(owned.get("createdAt").asString())).isAfter(LocalDate.of(2000, 1, 1).atStartOfDay());
		assertThat(reload(owned.get("id").asLong()).getUser().getEmail()).isEqualTo(email);
	}

	@ParameterizedTest
	@MethodSource("rejectedBodies")
	void h13ThroughH30_invalidCreateBodiesReturn400(String body) throws Exception {
		String token = login(registerUser(Role.USER));
		json(token, post("/api/transactions").content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors").isArray());
	}

	@ParameterizedTest
	@ValueSource(strings = { "[]", "{}" })
	void h18_arrayAndObjectAmountTokensReturn400WithoutPersisting(String amountToken) throws Exception {
		String email = registerUser(Role.USER);
		String token = login(email);
		long categoryId = createCategory(token, "Food", "EXPENSE");
		String body = "{\"amount\":" + amountToken
				+ ",\"type\":\"EXPENSE\",\"description\":\"Lunch\",\"transactionDate\":\"2026-12-16\",\"categoryId\":"
				+ categoryId + "}";

		json(token, post("/api/transactions").content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.error").value("Bad Request"))
				.andExpect(jsonPath("$.message").value("Malformed JSON request body"))
				.andExpect(jsonPath("$.path").value("/api/transactions"))
				.andExpect(jsonPath("$.timestamp").exists())
				.andExpect(jsonPath("$.fieldErrors").isArray())
				.andExpect(jsonPath("$.fieldErrors").isEmpty());

		transactionTemplate.executeWithoutResult(status -> {
			User user = userRepository.findByEmail(email).orElseThrow();
			assertThat(transactionRepository.findByUserId(user.getId())).isEmpty();
		});
	}

	@Test
	void h29AndH30_malformedMissingAndNullBodiesReturn400() throws Exception {
		String token = login(registerUser(Role.USER));
		mockMvc.perform(post("/api/transactions").header(HttpHeaders.AUTHORIZATION, bearer(token))
				.contentType(MediaType.APPLICATION_JSON).content("{"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Malformed JSON request body"));
		mockMvc.perform(post("/api/transactions").header(HttpHeaders.AUTHORIZATION, bearer(token))
				.contentType(MediaType.APPLICATION_JSON))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/transactions").header(HttpHeaders.AUTHORIZATION, bearer(token))
				.contentType(MediaType.APPLICATION_JSON).content("null"))
				.andExpect(status().isBadRequest());
	}

	@ParameterizedTest
	@MethodSource("endpoints")
	void h31ThroughH35_missingAndInvalidTokensAreRejected(String method, String path) throws Exception {
		String email = registerUser(Role.USER);
		String token = login(email);
		long categoryId = createCategory(token, "Food", "EXPENSE");
		long id = createTransaction(token, "12.50", "EXPENSE", "\"Lunch\"", "2026-12-16", categoryId);
		String resolved = path.replace("{id}", Long.toString(id));

		perform(method, resolved, null, validBody(categoryId)).andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("Bearer")))
				.andExpect(jsonPath("$.message").value("Authentication is required"));
		perform(method, resolved, "Bearer not-a-jwt", validBody(categoryId)).andExpect(status().isUnauthorized());
		JwtService expired = new JwtService(jwtProperties, Clock.offset(Clock.systemUTC(), Duration.ofHours(-2)));
		perform(method, resolved, "Bearer " + expired.generateToken(email), validBody(categoryId))
				.andExpect(status().isUnauthorized());
		String tampered = token.substring(0, token.length() - 2) + "zz";
		perform(method, resolved, "Bearer " + tampered, validBody(categoryId)).andExpect(status().isUnauthorized());
		json(token, get("/api/transactions/" + id)).andExpect(status().isOk());
	}

	@Test
	void h36ThroughH42_ownershipAndTypeRulesAreEnforced() throws Exception {
		String owner = registerUser(Role.USER);
		String other = registerUser(Role.USER);
		String admin = registerUser(Role.ADMIN);
		String ownerToken = login(owner);
		String otherToken = login(other);
		String adminToken = login(admin);
		long food = createCategory(ownerToken, "Food", "EXPENSE");
		long salary = createCategory(ownerToken, "Salary", "INCOME");
		long foreign = createCategory(otherToken, "Rent", "EXPENSE");
		long owned = createTransaction(ownerToken, "25.50", "EXPENSE", "\"Lunch\"", "2026-12-16", food);

		json(ownerToken, post("/api/transactions").content(txJson("10.00", "EXPENSE", "null", "2026-12-16", 9_000_000L)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Category not found"));
		json(ownerToken, post("/api/transactions").content(txJson("10.00", "EXPENSE", "null", "2026-12-16", foreign)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Category not found"));
		json(ownerToken, post("/api/transactions").content(txJson("10.00", "INCOME", "null", "2026-12-16", food)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Transaction type must match category type"));

		json(otherToken, get("/api/transactions/" + owned)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Transaction not found"));
		json(otherToken, put("/api/transactions/" + owned).content(txJson("11.00", "EXPENSE", "null", "2026-12-16",
				foreign))).andExpect(status().isNotFound());
		json(otherToken, delete("/api/transactions/" + owned)).andExpect(status().isNotFound());
		json(adminToken, get("/api/transactions/" + owned)).andExpect(status().isNotFound());
		json(adminToken, put("/api/transactions/" + owned).content(txJson("11.00", "EXPENSE", "null", "2026-12-16",
				food))).andExpect(status().isNotFound());
		json(adminToken, delete("/api/transactions/" + owned)).andExpect(status().isNotFound());
		json(ownerToken, get("/api/transactions/" + owned)).andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(owned));
		assertThat(salary).isPositive();
	}

	@Test
	void h43ThroughH60_retrievalListingFiltersSortingAndRename() throws Exception {
		String owner = registerUser(Role.USER);
		String other = registerUser(Role.USER);
		String token = login(owner);
		String otherToken = login(other);
		long food = createCategory(token, "Food", "EXPENSE");
		long travel = createCategory(token, "Travel", "EXPENSE");
		long salary = createCategory(token, "Salary", "INCOME");
		long foreign = createCategory(otherToken, "Rent", "EXPENSE");

		long foodEarly = createTransaction(token, "10.00", "EXPENSE", "\"Early\"", "2026-12-10", food);
		long foodLate = createTransaction(token, "40.00", "EXPENSE", "\"Late\"", "2026-12-15", food);
		long travelTx = createTransaction(token, "40.00", "EXPENSE", "\"Trip\"", "2026-12-15", travel);
		long salaryTx = createTransaction(token, "1000.00", "INCOME", "\"Pay\"", "2026-12-16", salary);
		long foreignTx = createTransaction(otherToken, "9.00", "EXPENSE", "\"Foreign\"", "2026-12-16", foreign);
		setCreatedAt(foodEarly, LocalDateTime.of(2026, 12, 10, 8, 0, 0));
		setCreatedAt(foodLate, LocalDateTime.of(2026, 12, 16, 8, 0, 0));
		setCreatedAt(travelTx, LocalDateTime.of(2026, 12, 16, 9, 0, 0));
		setCreatedAt(salaryTx, LocalDateTime.of(2026, 12, 16, 9, 0, 0));

		json(token, get("/api/transactions/" + foodEarly)).andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(foodEarly));
		json(token, get("/api/transactions/9000000000")).andExpect(status().isNotFound());

		MvcResult defaults = json(token, get("/api/transactions")).andExpect(status().isOk()).andReturn();
		JsonNode page = objectMapper.readTree(defaults.getResponse().getContentAsString());
		assertThat(page.propertyNames()).containsExactlyInAnyOrder("content", "page", "size", "totalElements",
				"totalPages", "first", "last");
		assertThat(page.get("page").asInt()).isZero();
		assertThat(page.get("size").asInt()).isEqualTo(20);
		assertThat(page.get("totalElements").asLong()).isEqualTo(4);
		assertThat(ids(page)).containsExactly(salaryTx, travelTx, foodLate, foodEarly);
		assertThat(ids(page)).doesNotContain(foreignTx);

		String empty = login(registerUser(Role.USER));
		json(empty, get("/api/transactions")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content").isEmpty())
				.andExpect(jsonPath("$.totalElements").value(0))
				.andExpect(jsonPath("$.first").value(true));

		assertThat(ids(json(token, get("/api/transactions").param("type", "INCOME")))).containsExactly(salaryTx);
		assertThat(ids(json(token, get("/api/transactions").param("type", "EXPENSE"))))
				.containsExactly(travelTx, foodLate, foodEarly);
		assertThat(ids(json(token, get("/api/transactions").param("categoryId", Long.toString(food)))))
				.containsExactly(foodLate, foodEarly);
		json(token, get("/api/transactions").param("categoryId", "9000000000"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());
		json(token, get("/api/transactions").param("categoryId", Long.toString(foreign)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty())
				.andExpect(jsonPath("$.message").doesNotExist());

		assertThat(ids(json(token, get("/api/transactions").param("startDate", "2026-12-15"))))
				.containsExactly(salaryTx, travelTx, foodLate);
		assertThat(ids(json(token, get("/api/transactions").param("endDate", "2026-12-15"))))
				.containsExactly(travelTx, foodLate, foodEarly);
		assertThat(ids(json(token, get("/api/transactions").param("type", "EXPENSE").param("categoryId",
				Long.toString(food)).param("startDate", "2026-12-10").param("endDate", "2026-12-15"))))
				.containsExactly(foodLate, foodEarly);

		MvcResult firstPage = json(token, get("/api/transactions").param("page", "0").param("size", "2"))
				.andExpect(status().isOk()).andReturn();
		JsonNode first = objectMapper.readTree(firstPage.getResponse().getContentAsString());
		assertThat(ids(first)).containsExactly(salaryTx, travelTx);
		assertThat(first.get("totalPages").asInt()).isEqualTo(2);
		assertThat(first.get("first").asBoolean()).isTrue();
		MvcResult overflow = json(token, get("/api/transactions").param("page", "9").param("size", "2"))
				.andExpect(status().isOk()).andReturn();
		JsonNode missing = objectMapper.readTree(overflow.getResponse().getContentAsString());
		assertThat(missing.get("content")).isEmpty();
		assertThat(missing.get("page").asInt()).isEqualTo(9);
		assertThat(missing.get("totalElements").asLong()).isEqualTo(4);
		assertThat(missing.get("first").asBoolean()).isFalse();
		assertThat(missing.get("last").asBoolean()).isTrue();

		assertThat(ids(json(token, get("/api/transactions").param("sortBy", "amount").param("sortDirection", "ASC"))))
				.containsExactly(foodEarly, travelTx, foodLate, salaryTx);
		assertThat(ids(json(token, get("/api/transactions").param("sortBy", "amount").param("sortDirection", "DESC"))))
				.containsExactly(salaryTx, travelTx, foodLate, foodEarly);
		assertThat(ids(json(token, get("/api/transactions").param("sortBy", "transactionDate").param("sortDirection",
				"ASC")))).containsExactly(foodEarly, travelTx, foodLate, salaryTx);
		assertThat(ids(json(token, get("/api/transactions").param("sortBy", "transactionDate").param("sortDirection",
				"DESC")))).containsExactly(salaryTx, travelTx, foodLate, foodEarly);
		assertThat(ids(json(token, get("/api/transactions").param("sortBy", "createdAt").param("sortDirection", "ASC"))))
				.containsExactly(foodEarly, foodLate, salaryTx, travelTx);
		assertThat(ids(json(token, get("/api/transactions").param("sortBy", "createdAt").param("sortDirection", "DESC"))))
				.containsExactly(salaryTx, travelTx, foodLate, foodEarly);
		assertThat(ids(json(token, get("/api/transactions").param("sortBy", "id").param("sortDirection", "ASC"))))
				.containsExactly(foodEarly, foodLate, travelTx, salaryTx);
		assertThat(ids(json(token, get("/api/transactions").param("sortBy", "id").param("sortDirection", "DESC"))))
				.containsExactly(salaryTx, travelTx, foodLate, foodEarly);
		json(token, get("/api/transactions").param("sortBy", "updatedAt"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Transaction filter is invalid"))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("sortBy"));

		json(token, put("/api/categories/" + food).content("{\"name\":\"Groceries\",\"type\":\"EXPENSE\"}"))
				.andExpect(status().isOk());
		json(token, get("/api/transactions/" + foodEarly)).andExpect(jsonPath("$.categoryName").value("Groceries"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "-1", "+1", "01", "1.0", "1e2", "abc", "9223372036854775808" })
	void h61AndH62_malformedPathIdsReturn400(String id) throws Exception {
		String token = login(registerUser(Role.USER));
		json(token, get("/api/transactions/" + id)).andExpect(status().isBadRequest());
		json(token, put("/api/transactions/" + id).content(validBody(1))).andExpect(status().isBadRequest());
		json(token, delete("/api/transactions/" + id)).andExpect(status().isBadRequest());
	}

	@ParameterizedTest
	@MethodSource("invalidQueries")
	void h63ThroughH70_invalidQueryParametersReturn400(String name, String value) throws Exception {
		String token = login(registerUser(Role.USER));
		json(token, get("/api/transactions").param(name, value)).andExpect(status().isBadRequest());
	}

	@Test
	void h65ThroughH67_offsetRepeatsAndBlankQueriesReturn400() throws Exception {
		String token = login(registerUser(Role.USER));
		json(token, get("/api/transactions").param("page", Integer.toString(Integer.MAX_VALUE)).param("size", "2"))
				.andExpect(status().isBadRequest());
		json(token, get("/api/transactions").param("page", "0").param("page", "0")).andExpect(status().isBadRequest());
		json(token, get("/api/transactions").param("size", "")).andExpect(status().isBadRequest());
		json(token, get("/api/transactions").param("type", " ")).andExpect(status().isBadRequest());
		json(token, get("/api/transactions").param("startDate", "2026-12-16").param("endDate", "2026-12-10"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void h71ThroughH79_updateDeleteAndUnsupportedMediaType() throws Exception {
		String email = registerUser(Role.USER);
		String token = login(email);
		long food = createCategory(token, "Food", "EXPENSE");
		long travel = createCategory(token, "Travel", "EXPENSE");
		long salary = createCategory(token, "Salary", "INCOME");
		long id = createTransaction(token, "25.50", "EXPENSE", "\"Lunch\"", "2026-12-16", food);
		Transaction before = reload(id);

		MvcResult updated = json(token, put("/api/transactions/" + id).content(txJson("30.00", "EXPENSE", "\"Dinner\"",
				"2026-12-15", food)))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode body = objectMapper.readTree(updated.getResponse().getContentAsString());
		assertThat(body.get("id").asLong()).isEqualTo(id);
		assertThat(body.get("amount").decimalValue()).isEqualByComparingTo("30.00");
		assertThat(body.get("description").asString()).isEqualTo("Dinner");
		assertThat(LocalDateTime.parse(body.get("createdAt").asString())).isEqualTo(before.getCreatedAt());
		assertThat(LocalDateTime.parse(body.get("updatedAt").asString()))
				.isAfterOrEqualTo(before.getUpdatedAt());
		assertThat(reload(id).getUser().getEmail()).isEqualTo(email);

		json(token, put("/api/transactions/" + id).content(txJson("30.00", "EXPENSE", "null", "2026-12-15", food)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.description").value(org.hamcrest.Matchers.nullValue()));
		json(token, put("/api/transactions/" + id).content(txJson("1000.00", "INCOME", "\"Pay\"", "2026-12-16", salary)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.type").value("INCOME"))
				.andExpect(jsonPath("$.categoryId").value(salary));

		json(token, put("/api/transactions/" + id).content(txJson("0.00", "INCOME", "null", "2026-12-16", salary)))
				.andExpect(status().isBadRequest());
		json(token, get("/api/transactions/" + id)).andExpect(jsonPath("$.type").value("INCOME"));
		assertThat(reload(id).getAmount()).isEqualByComparingTo("1000.00");

		mockMvc.perform(delete("/api/transactions/" + id).header(HttpHeaders.AUTHORIZATION, bearer(token)))
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));
		json(token, delete("/api/transactions/" + id)).andExpect(status().isNotFound());
		json(token, get("/api/transactions/" + id)).andExpect(status().isNotFound());
		assertThat(categoryRepository.findById(food)).isPresent();
		assertThat(userRepository.findByEmail(email)).isPresent();
		assertThat(travel).isPositive();

		mockMvc.perform(post("/api/transactions").header(HttpHeaders.AUTHORIZATION, bearer(token))
				.contentType(MediaType.TEXT_PLAIN).content("amount=1"))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(jsonPath("$.message").value("Unsupported media type"));
	}

	private static Stream<Arguments> rejectedBodies() {
		return Stream.of(
				Arguments.of("{\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-16\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":0,\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-16\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":-1,\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-16\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":10000000000000.00,\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-16\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":1.234,\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-16\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":1e2,\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-16\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":\"12.50\",\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-16\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":true,\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-16\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":12.50,\"transactionDate\":\"2026-12-16\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":12.50,\"type\":\"TRANSFER\",\"transactionDate\":\"2026-12-16\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":12.50,\"type\":\"expense\",\"transactionDate\":\"2026-12-16\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":12.50,\"type\":\"EXPENSE\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":12.50,\"type\":\"EXPENSE\",\"transactionDate\":\"2026-02-30\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":12.50,\"type\":\"EXPENSE\",\"transactionDate\":\"9999-12-31\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":12.50,\"type\":\"EXPENSE\",\"transactionDate\":\"0999-12-31\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":12.50,\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-16T00:00:00\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":12.50,\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-16\"}"),
				Arguments.of("{\"amount\":12.50,\"type\":\"EXPENSE\",\"transactionDate\":\"2026-12-16\",\"categoryId\":0}"),
				Arguments.of("{\"amount\":12.50,\"type\":\"EXPENSE\",\"description\":\"" + "D".repeat(501)
						+ "\",\"transactionDate\":\"2026-12-16\",\"categoryId\":1}"),
				Arguments.of("{\"amount\":12.50,\"type\":\"EXPENSE\",\"description\":1,\"transactionDate\":\"2026-12-16\",\"categoryId\":1}"));
	}

	private static Stream<Arguments> invalidQueries() {
		return Stream.of(
				Arguments.of("page", "-1"),
				Arguments.of("page", "01"),
				Arguments.of("page", "+1"),
				Arguments.of("size", "0"),
				Arguments.of("size", "101"),
				Arguments.of("size", "1.0"),
				Arguments.of("type", "expense"),
				Arguments.of("type", "TRANSFER"),
				Arguments.of("categoryId", "0"),
				Arguments.of("categoryId", "01"),
				Arguments.of("startDate", "2026-13-01"),
				Arguments.of("endDate", "2026-1-01"),
				Arguments.of("sortBy", "categoryName"),
				Arguments.of("sortBy", "updatedAt"),
				Arguments.of("sortDirection", "desc"));
	}

	private static Stream<Arguments> endpoints() {
		return Stream.of(
				Arguments.of("POST", "/api/transactions"),
				Arguments.of("GET", "/api/transactions"),
				Arguments.of("GET", "/api/transactions/{id}"),
				Arguments.of("PUT", "/api/transactions/{id}"),
				Arguments.of("DELETE", "/api/transactions/{id}"));
	}

	private static String txJson(String amount, String type, String descriptionJson, String date, long categoryId) {
		return "{\"amount\":" + amount + ",\"type\":\"" + type + "\",\"description\":" + descriptionJson
				+ ",\"transactionDate\":\"" + date + "\",\"categoryId\":" + categoryId + "}";
	}

	private static String validBody(long categoryId) {
		return txJson("12.50", "EXPENSE", "\"Lunch\"", "2026-12-16", categoryId);
	}

	private ResultActions json(String token, org.springframework.test.web.servlet.RequestBuilder builder)
			throws Exception {
		org.springframework.test.web.servlet.RequestBuilder request = builder;
		if (builder instanceof org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder http) {
			request = http.header(HttpHeaders.AUTHORIZATION, bearer(token)).contentType(MediaType.APPLICATION_JSON);
		}
		return mockMvc.perform(request);
	}

	private ResultActions perform(String method, String path, String authorization, String body) throws Exception {
		org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request = switch (method) {
			case "POST" -> post(path).contentType(MediaType.APPLICATION_JSON).content(body);
			case "PUT" -> put(path).contentType(MediaType.APPLICATION_JSON).content(body);
			case "DELETE" -> delete(path);
			default -> get(path);
		};
		if (authorization != null) {
			request.header(HttpHeaders.AUTHORIZATION, authorization);
		}
		return mockMvc.perform(request);
	}

	private long createCategory(String token, String name, String type) throws Exception {
		MvcResult result = json(token, post("/api/categories")
				.content("{\"name\":\"" + name + "\",\"type\":\"" + type + "\"}"))
				.andExpect(status().isCreated())
				.andReturn();
		return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
	}

	private long createTransaction(String token, String amount, String type, String descriptionJson, String date,
			long categoryId) throws Exception {
		MvcResult result = json(token, post("/api/transactions").content(txJson(amount, type, descriptionJson, date,
				categoryId))).andExpect(status().isCreated()).andReturn();
		return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
	}

	private void setCreatedAt(long id, LocalDateTime createdAt) {
		jdbcTemplate.update("UPDATE transactions SET created_at = ? WHERE id = ?", createdAt, id);
	}

	private String registerUser(Role role) throws Exception {
		String email = "transaction-api-" + UUID.randomUUID() + "@example.com";
		emails.add(email);
		if (role == Role.ADMIN) {
			transactionTemplate.executeWithoutResult(status -> userRepository.saveAndFlush(
					new User("Admin", email, passwordEncoder.encode(PASSWORD), Role.ADMIN)));
			return email;
		}
		mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(java.util.Map.of(
						"name", "User", "email", email, "password", PASSWORD))))
				.andExpect(status().isCreated());
		return email;
	}

	private String login(String email) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(java.util.Map.of("email", email, "password", PASSWORD))))
				.andExpect(status().isOk())
				.andReturn();
		return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asString();
	}

	private static String bearer(String token) {
		return "Bearer " + token;
	}

	private Transaction reload(long id) {
		return transactionTemplate.execute(status -> {
			Transaction transaction = transactionRepository.findById(id).orElseThrow();
			transaction.getUser().getEmail();
			transaction.getCategory().getName();
			return transaction;
		});
	}

	private List<Long> ids(ResultActions actions) throws Exception {
		return ids(objectMapper.readTree(actions.andReturn().getResponse().getContentAsString()));
	}

	private List<Long> ids(JsonNode page) {
		List<Long> ids = new ArrayList<>();
		page.get("content").forEach(node -> ids.add(node.get("id").asLong()));
		return ids;
	}

}
