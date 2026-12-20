package com.expensetracker.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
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
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;
import com.expensetracker.repository.CategoryRepository;
import com.expensetracker.repository.TransactionRepository;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.security.JwtService;

import io.jsonwebtoken.Jwts;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CategoryApiMockMvcIntegrationTest {

	private static final String PASSWORD = "Password1!";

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
					categoryRepository.deleteAll(categoryRepository.findByUserIdOrderByNameAscIdAsc(user.getId()));
					categoryRepository.flush();
					userRepository.delete(user);
				});
			}
		});
		emails.clear();
	}

	@Test
	void createReturns201LocationAndOnlyApprovedFields() throws Exception {
		String email = registerUser(Role.USER);
		String token = login(email);

		MvcResult created = json(token, post("/api/categories").content(categoryJson("Groceries", "EXPENSE", null)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("Groceries"))
				.andExpect(jsonPath("$.type").value("EXPENSE"))
				.andExpect(jsonPath("$.description").doesNotExist())
				.andExpect(jsonPath("$.createdAt").isNotEmpty())
				.andExpect(jsonPath("$.updatedAt").isNotEmpty())
				.andExpect(jsonPath("$.password").doesNotExist())
				.andExpect(jsonPath("$.userId").doesNotExist())
				.andExpect(jsonPath("$.role").doesNotExist())
				.andReturn();
		long id = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();
		created.getResponse().getHeaderNames();
		assertThat(created.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo("/api/categories/" + id);

		MvcResult income = json(token, post("/api/categories").content(categoryJson("Salary", "INCOME", "\"Pay\"")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.type").value("INCOME"))
				.andExpect(jsonPath("$.description").value("Pay"))
				.andReturn();
		long incomeId = objectMapper.readTree(income.getResponse().getContentAsString()).get("id").asLong();
		assertThat(reload(email, id).getUser().getEmail()).isEqualTo(email);
		assertThat(reload(email, incomeId).getType()).isEqualTo(TransactionType.INCOME);
	}

	@Test
	void createNormalizesTextAndRejectsDuplicateVariantsWithoutExtraRows() throws Exception {
		String email = registerUser(Role.USER);
		String token = login(email);
		long id = create(token, "  Café  ", "EXPENSE", "\"\\u3000Weekly  shop\\u00A0\"");
		Category stored = reload(email, id);
		assertThat(stored.getName()).isEqualTo("Café");
		assertThat(stored.getDescription()).isEqualTo("Weekly  shop");

		for (String duplicate : List.of("Café", "café", "  Café  ", "\u00A0Café\u3000")) {
			json(token, post("/api/categories").content(categoryJson(duplicate, "EXPENSE", "\"other\"")))
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.message").value("Category with this name and type already exists"))
					.andExpect(jsonPath("$.fieldErrors").isArray());
		}
		assertThat(categories(email)).hasSize(1);

		json(token, post("/api/categories").content(categoryJson("Café", "INCOME", null)))
				.andExpect(status().isCreated());
		String other = registerUser(Role.USER);
		json(login(other), post("/api/categories").content(categoryJson("Café", "EXPENSE", null)))
				.andExpect(status().isCreated());
		assertThat(categories(other)).hasSize(1);
	}

	@ParameterizedTest
	@MethodSource("rejectedBodies")
	void rejectedBodiesDoNotCreateOrChangeRows(String method, String body, int status, String message, String field,
			String fieldMessage) throws Exception {
		String email = registerUser(Role.USER);
		String token = login(email);
		Long existing = "PUT".equals(method)
				? create(token, "Keep", "EXPENSE", "\"Original\"")
				: null;

		ResultActions actions = "POST".equals(method)
				? json(token, post("/api/categories").content(body))
				: json(token, put("/api/categories/" + existing).content(body));
		actions.andExpect(status().is(status))
				.andExpect(jsonPath("$.status").value(status))
				.andExpect(jsonPath("$.message").value(message))
				.andExpect(jsonPath("$.fieldErrors").isArray())
				.andExpect(jsonPath("$.path").exists());
		if (field != null) {
			actions.andExpect(jsonPath("$.fieldErrors[?(@.field == '" + field + "')].message").value(hasSize(1)))
					.andExpect(jsonPath("$.fieldErrors[?(@.field == '" + field + "')].message").value(
							org.hamcrest.Matchers.contains(fieldMessage)));
		}
		if (existing == null) {
			assertThat(categories(email)).isEmpty();
		}
		else {
			Category stored = reload(email, existing);
			assertThat(stored.getName()).isEqualTo("Keep");
			assertThat(stored.getDescription()).isEqualTo("Original");
			assertThat(stored.getType()).isEqualTo(TransactionType.EXPENSE);
		}
	}

	@Test
	void acceptedLengthBoundariesAndDescriptionClearing() throws Exception {
		String email = registerUser(Role.USER);
		String token = login(email);
		String hundred = "N".repeat(100);
		long id = create(token, "\u00A0" + hundred + "\u00A0", "EXPENSE", "\"" + "D".repeat(255) + "\"");
		Category stored = reload(email, id);
		assertThat(stored.getName()).hasSize(100);
		assertThat(stored.getDescription()).hasSize(255);

		json(token, put("/api/categories/" + id).content(categoryJson("A", "EXPENSE", null)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.description").doesNotExist());
		assertThat(reload(email, id).getDescription()).isNull();
		assertThat(reload(email, id).getName()).hasSize(1);

		json(token, put("/api/categories/" + id).content(categoryJson("A", "EXPENSE", "\"Note\"")))
				.andExpect(status().isOk());
		json(token, put("/api/categories/" + id).content(categoryJson("A", "EXPENSE", "\"\"")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.description").doesNotExist());
		assertThat(reload(email, id).getDescription()).isNull();

		json(token, put("/api/categories/" + id).content(categoryJson("A", "EXPENSE", "\"Note\"")))
				.andExpect(status().isOk());
		json(token, put("/api/categories/" + id).content(categoryJson("A", "EXPENSE", "\"\\u00A0\\u3000\"")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.description").doesNotExist());
		assertThat(reload(email, id).getDescription()).isNull();
	}

	@Test
	void malformedBodyMissingBodyAndUnsupportedMediaType() throws Exception {
		String email = registerUser(Role.USER);
		String token = login(email);
		mockMvc.perform(post("/api/categories").header(HttpHeaders.AUTHORIZATION, bearer(token))
				.contentType(MediaType.APPLICATION_JSON).content("{"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Malformed JSON request body"))
				.andExpect(jsonPath("$.fieldErrors").isArray());
		mockMvc.perform(post("/api/categories").header(HttpHeaders.AUTHORIZATION, bearer(token))
				.contentType(MediaType.APPLICATION_JSON))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/categories").header(HttpHeaders.AUTHORIZATION, bearer(token))
				.contentType(MediaType.TEXT_PLAIN).content("name=Groceries"))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(jsonPath("$.message").value("Unsupported media type"));
		assertThat(categories(email)).isEmpty();
	}

	@ParameterizedTest
	@MethodSource("nonStringCategoryFields")
	void nonStringNameAndDescriptionAreRejected(String method, String body) throws Exception {
		String email = registerUser(Role.USER);
		String token = login(email);
		Long existing = "PUT".equals(method)
				? create(token, "Keep", "EXPENSE", "\"Original\"")
				: null;
		ResultActions actions = "POST".equals(method)
				? json(token, post("/api/categories").content(body))
				: json(token, put("/api/categories/" + existing).content(body));
		MvcResult result = actions.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.error").value("Bad Request"))
				.andExpect(jsonPath("$.message").value("Malformed JSON request body"))
				.andExpect(jsonPath("$.fieldErrors").isArray())
				.andExpect(jsonPath("$.fieldErrors").isEmpty())
				.andExpect(jsonPath("$.path").exists())
				.andExpect(jsonPath("$.timestamp").exists())
				.andReturn();
		String response = result.getResponse().getContentAsString();
		assertThat(response).doesNotContain("JSON strings");
		assertThat(response).doesNotContain("JsonToken");
		if (existing == null) {
			assertThat(categories(email)).isEmpty();
		}
		else {
			Category stored = reload(email, existing);
			assertThat(stored.getName()).isEqualTo("Keep");
			assertThat(stored.getDescription()).isEqualTo("Original");
			assertThat(stored.getType()).isEqualTo(TransactionType.EXPENSE);
			assertThat(stored.getUser().getEmail()).isEqualTo(email);
		}
	}

	@Test
	void stringValuesThatLookNumericOrBooleanAreAccepted() throws Exception {
		String email = registerUser(Role.USER);
		String token = login(email);
		MvcResult created = json(token, post("/api/categories")
				.content("{\"name\":\"123\",\"type\":\"EXPENSE\",\"description\":\"true\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("123"))
				.andExpect(jsonPath("$.description").value("true"))
				.andReturn();
		long id = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();
		Category stored = reload(email, id);
		assertThat(stored.getUser().getEmail()).isEqualTo(email);
		assertThat(stored.getName()).isEqualTo("123");
		assertThat(stored.getDescription()).isEqualTo("true");

		json(token, put("/api/categories/" + id)
				.content("{\"name\":\"true\",\"type\":\"EXPENSE\",\"description\":null}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("true"))
				.andExpect(jsonPath("$.description").doesNotExist());
		Category updated = reload(email, id);
		assertThat(updated.getName()).isEqualTo("true");
		assertThat(updated.getDescription()).isNull();
		assertThat(updated.getUser().getEmail()).isEqualTo(email);
	}

	@Test
	void listsFiltersAndOrdersOnlyTheAuthenticatedOwnersCategories() throws Exception {
		String userA = registerUser(Role.USER);
		String userB = registerUser(Role.USER);
		String admin = registerUser(Role.ADMIN);
		String tokenA = login(userA);
		String tokenB = login(userB);
		String tokenAdmin = login(admin);
		long zulu = create(tokenA, "Zulu", "EXPENSE", null);
		long alpha = create(tokenA, "Alpha", "EXPENSE", null);
		long marketIncome = create(tokenA, "Market", "INCOME", null);
		long marketExpense = create(tokenA, "Market", "EXPENSE", null);
		create(tokenB, "Pay", "INCOME", null);
		create(tokenAdmin, "AdminOnly", "EXPENSE", null);

		json(tokenA, get("/api/categories"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].id", org.hamcrest.Matchers.contains(
						(int) alpha, (int) marketIncome, (int) marketExpense, (int) zulu)));
		json(tokenA, get("/api/categories").param("type", "INCOME"))
				.andExpect(jsonPath("$[*].name", org.hamcrest.Matchers.contains("Market")))
				.andExpect(jsonPath("$[*].id", org.hamcrest.Matchers.contains((int) marketIncome)));
		json(tokenA, get("/api/categories").param("type", "EXPENSE"))
				.andExpect(jsonPath("$[*].name").value(org.hamcrest.Matchers.contains("Alpha", "Market", "Zulu")));
		json(tokenAdmin, get("/api/categories"))
				.andExpect(jsonPath("$[*].name").value(org.hamcrest.Matchers.contains("AdminOnly")));
		String empty = registerUser(Role.USER);
		json(login(empty), get("/api/categories")).andExpect(jsonPath("$").isEmpty());
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "   ", "income", "Expense", "0", " INCOME ", "TRANSFER" })
	void invalidTypeFiltersReturn400(String type) throws Exception {
		String token = login(registerUser(Role.USER));
		ResultActions actions = json(token, get("/api/categories").param("type", type))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Invalid request parameter"));
		if (!type.isBlank()) {
			actions.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(containsString(type))));
		}
	}

	@Test
	void repeatedTypeFilterReturns400() throws Exception {
		String token = login(registerUser(Role.USER));
		json(token, get("/api/categories").param("type", "INCOME").param("type", "EXPENSE"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Invalid request parameter"));
	}

	@Test
	void retrievalHidesForeignAndMissingCategories() throws Exception {
		String owner = registerUser(Role.USER);
		String other = registerUser(Role.USER);
		String admin = registerUser(Role.ADMIN);
		long id = create(login(owner), "Rent", "EXPENSE", "\"Home\"");
		json(login(owner), get("/api/categories/" + id))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Rent"));
		json(login(other), get("/api/categories/" + id))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Category not found"));
		json(login(admin), get("/api/categories/" + id))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Category not found"));
		json(login(owner), get("/api/categories/9000000000"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Category not found"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "-1", "abc", "1.5", "9223372036854775808", "01", "+1" })
	void invalidIdsReturn400ForGetPutAndDelete(String rawId) throws Exception {
		String token = login(registerUser(Role.USER));
		json(token, get("/api/categories/" + rawId))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Invalid request parameter"));
		json(token, put("/api/categories/" + rawId).content(categoryJson("Rent", "EXPENSE", null)))
				.andExpect(status().isBadRequest());
		json(token, delete("/api/categories/" + rawId)).andExpect(status().isBadRequest());
	}

	@Test
	void updateReplacesTextPreservesIdentityAndProtectsReferencedType() throws Exception {
		String owner = registerUser(Role.USER);
		String other = registerUser(Role.USER);
		String admin = registerUser(Role.ADMIN);
		String token = login(owner);
		long id = create(token, "groceries", "EXPENSE", "\"Old\"");
		Category before = reload(owner, id);
		json(token, put("/api/categories/" + id).content(categoryJson("groceries", "EXPENSE", "\"Old\"")))
				.andExpect(status().isOk());
		json(token, put("/api/categories/" + id).content(categoryJson("Groceries", "EXPENSE", null)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.description").doesNotExist());
		Category renamed = reload(owner, id);
		assertThat(renamed.getName()).isEqualTo("Groceries");
		assertThat(renamed.getDescription()).isNull();
		assertThat(renamed.getCreatedAt()).isEqualTo(before.getCreatedAt());
		assertThat(renamed.getUser().getId()).isEqualTo(before.getUser().getId());

		long otherId = create(login(other), "Shared", "EXPENSE", null);
		json(token, put("/api/categories/" + id).content(categoryJson("Shared", "EXPENSE", "\"Mine\"")))
				.andExpect(status().isOk());
		create(token, "Taken", "INCOME", null);
		json(token, put("/api/categories/" + id).content(categoryJson("Taken", "INCOME", "\"Mine\"")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Category with this name and type already exists"));
		assertThat(reload(owner, id).getType()).isEqualTo(TransactionType.EXPENSE);

		long unused = create(token, "Spare", "EXPENSE", null);
		json(token, put("/api/categories/" + unused).content(categoryJson("Spare", "INCOME", null)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.type").value("INCOME"));

		TransactionSnapshot transaction = persistTransaction(owner, id);
		json(token, put("/api/categories/" + id).content(categoryJson("Market", "EXPENSE", "\"Desk\"")))
				.andExpect(status().isOk());
		assertThat(reloadTransaction(transaction.id())).isEqualTo(transaction);
		Category beforeTypeChange = reload(owner, id);
		json(token, put("/api/categories/" + id).content(categoryJson("Market", "INCOME", "\"Desk\"")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(
						"Category type cannot be changed because it is used by transactions"));
		assertThat(reload(owner, id).getType()).isEqualTo(TransactionType.EXPENSE);
		assertThat(reload(owner, id).getName()).isEqualTo(beforeTypeChange.getName());
		assertThat(reloadTransaction(transaction.id())).isEqualTo(transaction);

		json(login(other), put("/api/categories/" + id).content(categoryJson("Stolen", "EXPENSE", null)))
				.andExpect(status().isNotFound());
		json(login(admin), put("/api/categories/" + id).content(categoryJson("Override", "INCOME", null)))
				.andExpect(status().isNotFound());
		json(token, put("/api/categories/9000000000").content(categoryJson("Missing", "EXPENSE", null)))
				.andExpect(status().isNotFound());
		assertThat(reload(owner, id).getName()).isEqualTo("Market");
		assertThat(reload(other, otherId).getName()).isEqualTo("Shared");
	}

	@Test
	void deleteUnusedCategoryAndProtectReferencedForeignAndInvalidState() throws Exception {
		String owner = registerUser(Role.USER);
		String other = registerUser(Role.USER);
		String admin = registerUser(Role.ADMIN);
		String token = login(owner);
		long keep = create(token, "Keep", "INCOME", null);
		long remove = create(token, "Remove", "EXPENSE", null);
		long foreign = create(login(other), "Foreign", "EXPENSE", null);
		String deletedBody = json(token, delete("/api/categories/" + remove))
				.andExpect(status().isNoContent())
				.andReturn()
				.getResponse()
				.getContentAsString();
		assertThat(deletedBody).isEmpty();
		json(token, get("/api/categories/" + remove)).andExpect(status().isNotFound());
		json(token, delete("/api/categories/" + remove)).andExpect(status().isNotFound());
		assertThat(categories(owner)).extracting(Category::getId).contains(keep);
		assertThat(userRepository.findByEmail(owner)).isPresent();

		TransactionSnapshot transaction = persistTransaction(owner, keep);
		json(token, delete("/api/categories/" + keep))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(
						"Category cannot be deleted because it is used by transactions"));
		assertThat(reload(owner, keep).getName()).isEqualTo("Keep");
		assertThat(reloadTransaction(transaction.id())).isEqualTo(transaction);

		json(token, delete("/api/categories/" + foreign)).andExpect(status().isNotFound());
		json(login(admin), delete("/api/categories/" + foreign)).andExpect(status().isNotFound());
		json(token, delete("/api/categories/9000000000")).andExpect(status().isNotFound());
		assertThat(reload(other, foreign).getName()).isEqualTo("Foreign");
	}

	@ParameterizedTest
	@MethodSource("endpoints")
	void missingAndInvalidTokensAreRejectedWithoutMutation(String method, String path) throws Exception {
		String email = registerUser(Role.USER);
		String token = login(email);
		long id = create(token, "Safe", "EXPENSE", "\"Stay\"");
		String resolvedPath = path.replace("{id}", Long.toString(id));
		Category before = reload(email, id);

		perform(method, resolvedPath, null, categoryJson("Hacked", "INCOME", "\"Changed\""))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("Bearer")))
				.andExpect(jsonPath("$.message").value("Authentication is required"));
		perform(method, resolvedPath, "Bearer ", categoryJson("Hacked", "INCOME", "\"Changed\""))
				.andExpect(status().isUnauthorized());
		perform(method, resolvedPath, "Bearer not-a-jwt", categoryJson("Hacked", "INCOME", "\"Changed\""))
				.andExpect(status().isUnauthorized());

		JwtService expired = new JwtService(jwtProperties, Clock.offset(Clock.systemUTC(), Duration.ofHours(-2)));
		perform(method, resolvedPath, "Bearer " + expired.generateToken(email),
				categoryJson("Hacked", "INCOME", "\"Changed\"")).andExpect(status().isUnauthorized());

		String valid = jwtService.generateToken(email);
		String tampered = valid.substring(0, valid.length() - 2) + "zz";
		perform(method, resolvedPath, "Bearer " + tampered, categoryJson("Hacked", "INCOME", "\"Changed\""))
				.andExpect(status().isUnauthorized());

		String wrongAlgorithm = Jwts.builder()
				.subject(email)
				.expiration(java.util.Date.from(java.time.Instant.now().plusSeconds(600)))
				.signWith(Jwts.SIG.HS384.key().build(), Jwts.SIG.HS384)
				.compact();
		perform(method, resolvedPath, "Bearer " + wrongAlgorithm, categoryJson("Hacked", "INCOME", "\"Changed\""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.password").doesNotExist());

		Category after = reload(email, id);
		assertThat(after.getName()).isEqualTo(before.getName());
		assertThat(after.getType()).isEqualTo(before.getType());
		assertThat(after.getDescription()).isEqualTo(before.getDescription());
		if ("GET".equals(method)) {
			assertThat(perform(method, resolvedPath, null, null).andReturn().getResponse().getContentAsString())
					.doesNotContain("Safe");
		}
	}

	@Test
	void clientOwnershipFieldsAndHeadersCannotOverrideThePrincipal() throws Exception {
		String owner = registerUser(Role.USER);
		String other = registerUser(Role.USER);
		long foreign = create(login(other), "Foreign", "EXPENSE", null);
		String body = """
				{"name":"Mine","type":"EXPENSE","userId":%d,"ownerId":%d,"user":{"id":%d},"owner":{"email":"%s"},"email":"%s","role":"ADMIN","id":%d,"createdAt":"2000-01-01T00:00:00","updatedAt":"2000-01-01T00:00:00"}
				""".formatted(foreign, foreign, foreign, other, other, foreign);
		MvcResult created = json(login(owner), post("/api/categories").content(body))
				.andExpect(status().isCreated())
				.andReturn();
		long id = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();
		Category stored = reload(owner, id);
		assertThat(stored.getUser().getEmail()).isEqualTo(owner);
		assertThat(stored.getId()).isNotEqualTo(foreign);
		assertThat(stored.getCreatedAt()).isAfter(LocalDate.of(2000, 1, 1).atStartOfDay());
		json(login(owner), get("/api/categories").param("userId", Long.toString(foreign))
				.header("X-User-Email", other))
				.andExpect(jsonPath("$[*].name").value(org.hamcrest.Matchers.contains("Mine")));
	}

	private static Stream<Arguments> nonStringCategoryFields() {
		List<String> tokens = List.of(
				"1",
				"1.5",
				"true",
				"false",
				"[]",
				"[\"Shop\"]",
				"{}",
				"{\"value\":\"Shop\"}");
		List<Arguments> arguments = new ArrayList<>();
		for (String method : List.of("POST", "PUT")) {
			for (String token : tokens) {
				arguments.add(Arguments.of(method,
						"{\"name\":" + token + ",\"type\":\"EXPENSE\",\"description\":\"Shop\"}"));
				arguments.add(Arguments.of(method,
						"{\"name\":\"Groceries\",\"type\":\"EXPENSE\",\"description\":" + token + "}"));
			}
		}
		return arguments.stream();
	}

	private static Stream<Arguments> rejectedBodies() {
		String longName = "N".repeat(101);
		String longDescription = "D".repeat(256);
		List<Arguments> arguments = new ArrayList<>();
		for (String method : List.of("POST", "PUT")) {
			arguments.add(Arguments.of(method, categoryJson(null, "EXPENSE", null), 400, "Validation failed", "name",
					"Category name is required"));
			arguments.add(Arguments.of(method, "{\"name\":null,\"type\":\"EXPENSE\"}", 400, "Validation failed", "name",
					"Category name is required"));
			arguments.add(Arguments.of(method, categoryJson("", "EXPENSE", null), 400, "Validation failed", "name",
					"Category name is required"));
			arguments.add(Arguments.of(method, categoryJson("   ", "EXPENSE", null), 400, "Validation failed", "name",
					"Category name is required"));
			arguments.add(Arguments.of(method, categoryJson("\u00A0\u3000", "EXPENSE", null), 400, "Validation failed",
					"name", "Category name is required"));
			arguments.add(Arguments.of(method, categoryJson(longName, "EXPENSE", null), 400, "Validation failed", "name",
					"Category name must be at most 100 characters"));
			arguments.add(Arguments.of(method, "{\"name\":\"Groceries\"}", 400, "Validation failed", "type",
					"Category type is required"));
			arguments.add(Arguments.of(method, "{\"name\":\"Groceries\",\"type\":null}", 400, "Validation failed", "type",
					"Category type is required"));
			arguments.add(Arguments.of(method, categoryJson("Groceries", "income", null), 400,
					"Malformed JSON request body", null, null));
			arguments.add(Arguments.of(method, categoryJson("Groceries", "TRANSFER", null), 400,
					"Malformed JSON request body", null, null));
			arguments.add(Arguments.of(method, "{\"name\":\"Groceries\",\"type\":0}", 400, "Malformed JSON request body",
					null, null));
			arguments.add(Arguments.of(method, "{\"name\":\"Groceries\",\"type\":\"0\"}", 400,
					"Malformed JSON request body", null, null));
			arguments.add(Arguments.of(method, "{\"name\":\"Groceries\",\"type\":true}", 400,
					"Malformed JSON request body", null, null));
			arguments.add(Arguments.of(method, "{\"name\":\"Groceries\",\"type\":[\"INCOME\"]}", 400,
					"Malformed JSON request body", null, null));
			arguments.add(Arguments.of(method, "{\"name\":\"Groceries\",\"type\":{\"value\":\"INCOME\"}}", 400,
					"Malformed JSON request body", null, null));
			arguments.add(Arguments.of(method, categoryJson("Groceries", " INCOME ", null), 400,
					"Malformed JSON request body", null, null));
			arguments.add(Arguments.of(method, categoryJson("Groceries", "EXPENSE", "\"" + longDescription + "\""), 400,
					"Validation failed", "description", "Category description must be at most 255 characters"));
		}
		return arguments.stream();
	}

	private static Stream<Arguments> endpoints() {
		return Stream.of(
				Arguments.of("POST", "/api/categories"),
				Arguments.of("GET", "/api/categories"),
				Arguments.of("GET", "/api/categories/{id}"),
				Arguments.of("PUT", "/api/categories/{id}"),
				Arguments.of("DELETE", "/api/categories/{id}"));
	}

	private static String categoryJson(String name, String type, String descriptionJson) {
		String nameJson = name == null ? "null" : "\"" + name.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
		String typeJson = type == null ? "null" : "\"" + type + "\"";
		if (descriptionJson == null) {
			return "{\"name\":" + nameJson + ",\"type\":" + typeJson + "}";
		}
		return "{\"name\":" + nameJson + ",\"type\":" + typeJson + ",\"description\":" + descriptionJson + "}";
	}

	private ResultActions json(String token, org.springframework.test.web.servlet.RequestBuilder builder) throws Exception {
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

	private long create(String token, String name, String type, String descriptionJson) throws Exception {
		MvcResult result = json(token, post("/api/categories").content(categoryJson(name, type, descriptionJson)))
				.andExpect(status().isCreated())
				.andReturn();
		return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
	}

	private String registerUser(Role role) throws Exception {
		String email = "category-api-" + UUID.randomUUID() + "@example.com";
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
		JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
		return body.get("accessToken").asString();
	}

	private static String bearer(String token) {
		return "Bearer " + token;
	}

	private Category reload(String email, long id) {
		return transactionTemplate.execute(status -> {
			User owner = userRepository.findByEmail(email).orElseThrow();
			Category category = categoryRepository.findByIdAndUserId(id, owner.getId()).orElseThrow();
			category.getUser().getId();
			category.getUser().getEmail();
			return category;
		});
	}

	private List<Category> categories(String email) {
		return transactionTemplate.execute(status -> {
			User owner = userRepository.findByEmail(email).orElseThrow();
			return new ArrayList<>(categoryRepository.findByUserIdOrderByNameAscIdAsc(owner.getId()));
		});
	}

	private TransactionSnapshot persistTransaction(String email, long categoryId) {
		return transactionTemplate.execute(status -> {
			User owner = userRepository.findByEmail(email).orElseThrow();
			Category category = categoryRepository.findByIdAndUserId(categoryId, owner.getId()).orElseThrow();
			Transaction transaction = new Transaction(new BigDecimal("12.50"), TransactionType.EXPENSE,
					LocalDate.of(2026, 12, 16), owner, category);
			transaction.setDescription("Lunch");
			Transaction saved = transactionRepository.saveAndFlush(transaction);
			return snapshot(saved);
		});
	}

	private TransactionSnapshot reloadTransaction(Long id) {
		return transactionTemplate.execute(status -> snapshot(transactionRepository.findById(id).orElseThrow()));
	}

	private static TransactionSnapshot snapshot(Transaction transaction) {
		return new TransactionSnapshot(transaction.getId(), transaction.getAmount(), transaction.getType(),
				transaction.getDescription(), transaction.getTransactionDate(), transaction.getCategory().getId(),
				transaction.getUser().getId());
	}

	private record TransactionSnapshot(Long id, BigDecimal amount, TransactionType type, String description,
			LocalDate transactionDate, Long categoryId, Long userId) {
	}

}
