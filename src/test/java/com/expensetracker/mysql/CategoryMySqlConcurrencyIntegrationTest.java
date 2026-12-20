package com.expensetracker.mysql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.expensetracker.dto.request.CategoryCreateRequest;
import com.expensetracker.dto.request.CategoryUpdateRequest;
import com.expensetracker.dto.request.RegisterRequest;
import com.expensetracker.dto.response.CategoryResponse;
import com.expensetracker.dto.response.UserResponse;
import com.expensetracker.entity.Category;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;
import com.expensetracker.exception.DuplicateCategoryException;
import com.expensetracker.repository.CategoryRepository;
import com.expensetracker.repository.TransactionRepository;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.service.AuthService;
import com.expensetracker.service.CategoryService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql-category-it")
@ContextConfiguration(initializers = MySqlCategoryIntegrationSafetyInitializer.class)
@EnabledIfEnvironmentVariable(named = "MYSQL_CATEGORY_IT", matches = "true")
class CategoryMySqlConcurrencyIntegrationTest {

	private static final String APPROVED_DATABASE = "expense_tracker_category_it";

	private static final String PASSWORD = "Password1!";

	private static final String ACCENTED_CAFE = "Caf\u00E9";

	private static final int BARRIER_SECONDS = 10;

	private static final int RACE_SECONDS = 30;

	private static final int LOCK_OBSERVE_SECONDS = 10;

	private static final int LOCK_POLL_MILLIS = 50;

	private static final int HOLDER_ACQUIRE_SECONDS = 15;

	private static final int HOLDER_RELEASE_SECONDS = 20;

	private static final int WORKER_JOIN_SECONDS = 25;

	private static final int SHUTDOWN_SECONDS = 25;

	private static final int SHUTDOWN_NOW_SECONDS = 5;

	private static final int HOLDER_TRANSACTION_SECONDS = 40;

	private static final String LOCK_WAIT_SQL = """
			SELECT requesting.ENGINE_TRANSACTION_ID,
					requesting.LOCK_DATA,
					blocking.ENGINE_TRANSACTION_ID,
					blocking.LOCK_DATA,
					blocking_thread.PROCESSLIST_ID,
					requesting_thread.PROCESSLIST_ID
			FROM performance_schema.data_lock_waits wait
			INNER JOIN performance_schema.data_locks requesting
					ON requesting.ENGINE_LOCK_ID = wait.REQUESTING_ENGINE_LOCK_ID
			INNER JOIN performance_schema.data_locks blocking
					ON blocking.ENGINE_LOCK_ID = wait.BLOCKING_ENGINE_LOCK_ID
			INNER JOIN performance_schema.threads blocking_thread
					ON blocking_thread.THREAD_ID = blocking.THREAD_ID
			INNER JOIN performance_schema.threads requesting_thread
					ON requesting_thread.THREAD_ID = requesting.THREAD_ID
			WHERE blocking_thread.PROCESSLIST_ID = ?
					AND LOWER(requesting.OBJECT_SCHEMA) = LOWER(DATABASE())
					AND LOWER(blocking.OBJECT_SCHEMA) = LOWER(DATABASE())
					AND LOWER(requesting.OBJECT_NAME) = 'users'
					AND LOWER(blocking.OBJECT_NAME) = 'users'
					AND requesting.LOCK_STATUS = 'WAITING'
					AND blocking.LOCK_STATUS = 'GRANTED'
					AND requesting.LOCK_TYPE = 'RECORD'
					AND blocking.LOCK_TYPE = 'RECORD'
			""";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private AuthService authService;

	@Autowired
	private CategoryService categoryService;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TransactionRepository transactionRepository;

	private TransactionTemplate transactionTemplate;

	private final List<Fixture> fixtures = new ArrayList<>();

	private final AtomicBoolean workersTerminated = new AtomicBoolean(true);

	@BeforeEach
	void setUp() throws SQLException {
		transactionTemplate = new TransactionTemplate(transactionManager);
		requireApprovedDatabase();
	}

	@AfterEach
	void deleteFixtures() throws SQLException {
		if (!workersTerminated.get()) {
			throw new IllegalStateException(
					"Fixture cleanup was not performed because a concurrency worker may still hold a transaction");
		}
		requireApprovedDatabase();
		List<Fixture> pending = List.copyOf(fixtures);
		transactionTemplate.executeWithoutResult(status -> {
			for (Fixture fixture : pending) {
				User user = userRepository.findByEmail(fixture.email()).orElse(null);
				if (user == null) {
					continue;
				}
				Long userId = user.getId();
				for (Transaction transaction : transactionRepository.findByUserId(userId)) {
					transactionRepository.delete(transaction);
				}
				transactionRepository.flush();
				for (Category category : categoryRepository.findByUserId(userId)) {
					categoryRepository.delete(category);
				}
				categoryRepository.flush();
				userRepository.delete(user);
				userRepository.flush();
			}
		});
		for (Fixture fixture : pending) {
			assertThat(userRepository.findByEmail(fixture.email())).isEmpty();
			if (fixture.userId() != null) {
				assertThat(count("categories", fixture.userId())).isZero();
				assertThat(count("transactions", fixture.userId())).isZero();
				assertThat(jdbcTemplate.queryForObject(
						"SELECT COUNT(*) FROM users WHERE id = ?", Integer.class, fixture.userId())).isZero();
			}
		}
		fixtures.clear();
	}

	@Test
	void identicalConcurrentCreationPersistsOneCategory() throws Exception {
		String email = register("Owner");
		RaceResult<CategoryResponse> result = race(
				() -> categoryService.createCategory(email,
						new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null)),
				() -> categoryService.createCategory(email,
						new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null)));

		CategoryResponse winner = singleWinner(result);
		assertPersistedWinner(email, winner, "Groceries", TransactionType.EXPENSE);
		assertThat(categoryCount(email)).isEqualTo(1);
	}

	@Test
	void caseVariantConcurrentCreationPersistsOneCategory() throws Exception {
		String email = register("Owner");
		RaceResult<CategoryResponse> result = race(
				() -> categoryService.createCategory(email,
						new CategoryCreateRequest("Food", TransactionType.EXPENSE, null)),
				() -> categoryService.createCategory(email,
						new CategoryCreateRequest("food", TransactionType.EXPENSE, null)));

		CategoryResponse winner = singleWinner(result);
		assertThat(winner.name()).isIn("Food", "food");
		assertPersistedWinner(email, winner, winner.name(), TransactionType.EXPENSE);
		assertThat(categoryCount(email)).isEqualTo(1);
	}

	@Test
	void whitespaceVariantConcurrentCreationPersistsOneCategory() throws Exception {
		String email = register("Owner");
		RaceResult<CategoryResponse> result = race(
				() -> categoryService.createCategory(email,
						new CategoryCreateRequest("  Food  ", TransactionType.EXPENSE, null)),
				() -> categoryService.createCategory(email,
						new CategoryCreateRequest("\u00A0Food\u3000", TransactionType.EXPENSE, null)));

		CategoryResponse winner = singleWinner(result);
		assertPersistedWinner(email, winner, "Food", TransactionType.EXPENSE);
		assertThat(categoryCount(email)).isEqualTo(1);
	}

	@Test
	void accentEquivalentConcurrentCreationPersistsOneCategory() throws Exception {
		assertThat(ACCENTED_CAFE).hasSize(4);
		assertThat(ACCENTED_CAFE.codePointAt(3)).isEqualTo(0x00E9);
		Number equivalent = jdbcTemplate.queryForObject(
				"SELECT (? COLLATE utf8mb4_unicode_ci) = (? COLLATE utf8mb4_unicode_ci)",
				Number.class, "Cafe", ACCENTED_CAFE);
		assertThat(equivalent.intValue()).isEqualTo(1);

		String email = register("Owner");
		RaceResult<CategoryResponse> result = race(
				() -> categoryService.createCategory(email,
						new CategoryCreateRequest("Cafe", TransactionType.EXPENSE, null)),
				() -> categoryService.createCategory(email,
						new CategoryCreateRequest(ACCENTED_CAFE, TransactionType.EXPENSE, null)));

		CategoryResponse winner = singleWinner(result);
		assertThat(winner.name()).isIn("Cafe", ACCENTED_CAFE);
		assertPersistedWinner(email, winner, winner.name(), TransactionType.EXPENSE);
		assertThat(categoryCount(email)).isEqualTo(1);
	}

	@Test
	void differentOwnersMayCreateTheSameCategoryConcurrently() throws Exception {
		String first = register("First");
		String second = register("Second");
		RaceResult<OwnedCategory> result = race(
				() -> new OwnedCategory(first, categoryService.createCategory(first,
						new CategoryCreateRequest("Shared", TransactionType.EXPENSE, "First note"))),
				() -> new OwnedCategory(second, categoryService.createCategory(second,
						new CategoryCreateRequest("Shared", TransactionType.EXPENSE, "Second note"))));

		assertThat(result.failures()).isEmpty();
		assertThat(result.duplicates()).isZero();
		assertThat(result.successes()).hasSize(2);
		for (OwnedCategory created : result.successes()) {
			assertPersistedWinner(created.email(), created.response(), "Shared", TransactionType.EXPENSE);
			assertThat(categoryCount(created.email())).isEqualTo(1);
			assertThat(snapshot(created.response().id()).description()).isEqualTo(created.response().description());
		}
		assertThat(result.successes()).extracting(OwnedCategory::email).containsExactlyInAnyOrder(first, second);
	}

	@Test
	void differentTypesMayBeCreatedConcurrently() throws Exception {
		String email = register("Owner");
		RaceResult<CategoryResponse> result = race(
				() -> categoryService.createCategory(email,
						new CategoryCreateRequest("Salary", TransactionType.EXPENSE, null)),
				() -> categoryService.createCategory(email,
						new CategoryCreateRequest("Salary", TransactionType.INCOME, null)));

		assertThat(result.failures()).isEmpty();
		assertThat(result.duplicates()).isZero();
		assertThat(result.successes()).hasSize(2);
		assertThat(result.successes()).extracting(CategoryResponse::type)
				.containsExactlyInAnyOrder(TransactionType.EXPENSE, TransactionType.INCOME);
		for (CategoryResponse created : result.successes()) {
			assertPersistedWinner(email, created, "Salary", created.type());
		}
		assertThat(categoryCount(email)).isEqualTo(2);
	}

	@Test
	void conflictingConcurrentUpdatesPersistOneName() throws Exception {
		String email = register("Owner");
		CategoryResponse alpha = categoryService.createCategory(email,
				new CategoryCreateRequest("Alpha", TransactionType.EXPENSE, "Alpha original"));
		CategoryResponse beta = categoryService.createCategory(email,
				new CategoryCreateRequest("Beta", TransactionType.EXPENSE, "Beta original"));
		int precision = datetimePrecision();
		CategorySnapshot alphaBefore = snapshot(alpha.id());
		CategorySnapshot betaBefore = snapshot(beta.id());

		RaceResult<CategoryResponse> result = race(
				() -> categoryService.updateCategory(email, alpha.id(),
						new CategoryUpdateRequest("Shared", TransactionType.EXPENSE, "from-alpha")),
				() -> categoryService.updateCategory(email, beta.id(),
						new CategoryUpdateRequest("Shared", TransactionType.EXPENSE, "from-beta")));

		CategoryResponse winner = singleWinner(result);
		assertThat(winner.description()).isIn("from-alpha", "from-beta");
		CategorySnapshot winnerBefore = "from-alpha".equals(winner.description()) ? alphaBefore : betaBefore;
		CategorySnapshot loserBefore = winnerBefore == alphaBefore ? betaBefore : alphaBefore;
		assertThat(winner.id()).isEqualTo(winnerBefore.id());

		assertThat(categoryCount(email)).isEqualTo(2);
		CategorySnapshot winnerAfter = snapshot(winnerBefore.id());
		CategorySnapshot loserAfter = snapshot(loserBefore.id());
		assertThat(winnerAfter.name()).isEqualTo("Shared");
		assertThat(winnerAfter.description()).isEqualTo(winner.description());
		assertThat(winnerAfter.type()).isEqualTo("EXPENSE");
		assertThat(winnerAfter.userId()).isEqualTo(winnerBefore.userId());
		assertSameMoment(winnerAfter.createdAt(), winnerBefore.createdAt(), precision);
		assertThat(winnerAfter.updatedAt()).isNotNull();
		assertUnchanged(loserAfter, loserBefore, precision);
		assertSameMoment(alphaBefore.createdAt(), snapshot(alpha.id()).createdAt(), precision);
		assertSameMoment(betaBefore.createdAt(), snapshot(beta.id()).createdAt(), precision);
	}

	@Test
	void concurrentCreateAndUpdateAllowOneWinner() throws Exception {
		String email = register("Owner");
		CategoryResponse alpha = categoryService.createCategory(email,
				new CategoryCreateRequest("Alpha", TransactionType.INCOME, "Alpha original"));
		CategoryResponse beta = categoryService.createCategory(email,
				new CategoryCreateRequest("Beta", TransactionType.EXPENSE, "Beta original"));
		int precision = datetimePrecision();
		CategorySnapshot alphaBefore = snapshot(alpha.id());
		CategorySnapshot betaBefore = snapshot(beta.id());

		RaceResult<Attempt> result = race(
				() -> new Attempt("create", categoryService.createCategory(email,
						new CategoryCreateRequest("Target", TransactionType.EXPENSE, "created-target"))),
				() -> new Attempt("update", categoryService.updateCategory(email, beta.id(),
						new CategoryUpdateRequest("Target", TransactionType.EXPENSE, "updated-target"))));

		assertThat(result.failures()).isEmpty();
		assertThat(result.duplicates()).isEqualTo(1);
		assertThat(result.successes()).hasSize(1);
		Attempt winner = result.successes().get(0);
		assertUnchanged(snapshot(alpha.id()), alphaBefore, precision);

		if ("create".equals(winner.operation())) {
			assertThat(categoryCount(email)).isEqualTo(3);
			assertUnchanged(snapshot(beta.id()), betaBefore, precision);
			CategorySnapshot created = snapshot(winner.response().id());
			assertThat(created.id()).isNotIn(alpha.id(), beta.id());
			assertThat(created.name()).isEqualTo("Target");
			assertThat(created.description()).isEqualTo("created-target");
			assertThat(created.type()).isEqualTo("EXPENSE");
			assertThat(created.userId()).isEqualTo(userId(email));
			assertThat(ids(email)).containsExactlyInAnyOrder(alpha.id(), beta.id(), created.id());
		}
		else {
			assertThat(winner.operation()).isEqualTo("update");
			assertThat(winner.response().id()).isEqualTo(beta.id());
			assertThat(categoryCount(email)).isEqualTo(2);
			CategorySnapshot updated = snapshot(beta.id());
			assertThat(updated.name()).isEqualTo("Target");
			assertThat(updated.description()).isEqualTo("updated-target");
			assertThat(updated.type()).isEqualTo("EXPENSE");
			assertThat(updated.userId()).isEqualTo(betaBefore.userId());
			assertSameMoment(updated.createdAt(), betaBefore.createdAt(), precision);
			assertThat(updated.updatedAt()).isNotNull();
			assertThat(ids(email)).containsExactlyInAnyOrder(alpha.id(), beta.id());
		}
	}

	@Test
	void ownerRowLockSerializesCategoryCreation() throws Exception {
		String email = register("Owner");
		LockObservation observation = holdOwnerLockUntilServiceWaits(email, () -> categoryService.createCategory(
				email, new CategoryCreateRequest("Serialized", TransactionType.EXPENSE, null)));

		assertThat(observation.serviceFailure()).isNull();
		assertThat(observation.finishedBeforeLockWait()).isFalse();
		assertThat(observation.waits()).isNotEmpty();
		assertThat(observation.requestingConnectionId()).isNotEqualTo(observation.holderConnectionId());
		for (LockWait wait : observation.waits()) {
			assertThat(wait.blockingConnectionId()).isEqualTo(observation.holderConnectionId());
			assertThat(wait.requestingConnectionId()).isEqualTo(observation.requestingConnectionId());
			assertThat(wait.requestingTransactionId()).isNotEqualTo(wait.blockingTransactionId());
			assertThat(ownerLockDataAllows(wait.requestingLockData(), userId(email))).isTrue();
			assertThat(ownerLockDataAllows(wait.blockingLockData(), userId(email))).isTrue();
		}
		assertPersistedWinner(email, observation.response(), "Serialized", TransactionType.EXPENSE);
		assertThat(categoryCount(email)).isEqualTo(1);
	}

	@Test
	void blockedServiceTransactionUsesReadCommitted() throws Exception {
		String email = register("Owner");
		LockObservation observation = holdOwnerLockUntilServiceWaits(email, () -> categoryService.createCategory(
				email, new CategoryCreateRequest("Isolated", TransactionType.EXPENSE, null)));

		assertThat(observation.serviceFailure()).isNull();
		assertThat(observation.finishedBeforeLockWait()).isFalse();
		assertThat(observation.waits()).isNotEmpty();
		assertThat(observation.requestingConnectionId()).isNotEqualTo(observation.holderConnectionId());
		assertThat(observation.isolationState()).isEqualTo("LOCK WAIT");
		assertThat(observation.isolationLevel()).isEqualTo("READ COMMITTED");
		assertPersistedWinner(email, observation.response(), "Isolated", TransactionType.EXPENSE);
		assertThat(categoryCount(email)).isEqualTo(1);
	}

	@Test
	void concurrentAuthenticatedHttpCreationPersistsOneCategory() throws Exception {
		String email = register("Http");
		String token = login(email);
		String body = objectMapper.writeValueAsString(Map.of(
				"name", "Groceries",
				"type", "EXPENSE",
				"userId", 999,
				"ownerId", 999));
		RaceResult<HttpSnapshot> result = race(
				() -> postCategory(token, body),
				() -> postCategory(token, body));

		assertThat(result.failures()).isEmpty();
		assertThat(result.duplicates()).isZero();
		assertThat(result.successes()).hasSize(2);
		HttpSnapshot created = result.successes().stream().filter(snapshot -> snapshot.status() == 201).findFirst()
				.orElseThrow(() -> new AssertionError("concurrent create did not return HTTP 201"));
		HttpSnapshot conflict = result.successes().stream().filter(snapshot -> snapshot.status() == 409).findFirst()
				.orElseThrow(() -> new AssertionError("concurrent create did not return HTTP 409"));
		assertThat(result.successes()).extracting(HttpSnapshot::status).containsExactlyInAnyOrder(201, 409);

		JsonNode createdJson = objectMapper.readTree(created.body());
		long id = createdJson.get("id").asLong();
		assertThat(created.location()).isEqualTo("/api/categories/" + id);
		assertThat(createdJson.get("name").asString()).isEqualTo("Groceries");
		assertThat(createdJson.get("type").asString()).isEqualTo("EXPENSE");
		assertThat(createdJson.get("createdAt").asString()).isNotBlank();
		assertThat(createdJson.get("updatedAt").asString()).isNotBlank();
		assertThat(createdJson.has("password")).isFalse();
		assertThat(createdJson.has("accessToken")).isFalse();
		assertThat(createdJson.has("user")).isFalse();
		assertThat(createdJson.has("userId")).isFalse();
		assertThat(createdJson.has("ownerId")).isFalse();
		assertThat(createdJson.has("role")).isFalse();
		assertNoSecrets(created.body(), token);

		JsonNode conflictJson = objectMapper.readTree(conflict.body());
		assertThat(conflictJson.get("status").asInt()).isEqualTo(409);
		assertThat(conflictJson.get("error").asString()).isEqualTo("Conflict");
		assertThat(conflictJson.get("message").asString()).isEqualTo(DuplicateCategoryException.MESSAGE);
		assertThat(conflictJson.get("path").asString()).isEqualTo("/api/categories");
		assertThat(conflictJson.get("fieldErrors").isArray()).isTrue();
		assertThat(conflictJson.get("fieldErrors")).isEmpty();
		assertNoSecrets(conflict.body(), token);
		assertThat(conflict.body()).doesNotContain("uk_categories_user_name_type");
		assertThat(conflict.body()).doesNotContain("Duplicate entry");
		assertThat(conflict.body()).doesNotContain("SQL");

		CategorySnapshot stored = snapshot(id);
		assertThat(stored.name()).isEqualTo("Groceries");
		assertThat(stored.type()).isEqualTo("EXPENSE");
		assertThat(stored.userId()).isEqualTo(userId(email));
		assertThat(categoryCount(email)).isEqualTo(1);
	}

	private CategoryResponse singleWinner(RaceResult<CategoryResponse> result) {
		assertThat(result.failures()).isEmpty();
		assertThat(result.duplicates()).isEqualTo(1);
		assertThat(result.successes()).hasSize(1);
		return result.successes().get(0);
	}

	private void assertPersistedWinner(String email, CategoryResponse winner, String name, TransactionType type) {
		assertThat(winner.name()).isEqualTo(name);
		assertThat(winner.type()).isEqualTo(type);
		CategorySnapshot stored = snapshot(winner.id());
		assertThat(stored.name()).isEqualTo(name);
		assertThat(stored.type()).isEqualTo(type.name());
		assertThat(stored.userId()).isEqualTo(userId(email));
	}

	private LockObservation holdOwnerLockUntilServiceWaits(String email, Callable<CategoryResponse> serviceCall)
			throws Exception {
		workersTerminated.set(false);
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		AtomicBoolean serviceFinished = new AtomicBoolean();
		AtomicReference<CategoryResponse> response = new AtomicReference<>();
		AtomicReference<Throwable> serviceFailure = new AtomicReference<>();
		AtomicReference<Long> holderConnection = new AtomicReference<>();
		ExecutorService executor = Executors.newFixedThreadPool(2);
		TransactionTemplate holderTransaction = new TransactionTemplate(transactionManager);
		holderTransaction.setTimeout(HOLDER_TRANSACTION_SECONDS);
		Throwable failure = null;
		LockObservation observation = null;
		try {
			Future<?> holder = executor.submit(() -> holderTransaction.executeWithoutResult(status -> {
				userRepository.findByEmailForUpdate(email).orElseThrow();
				Number connectionId = jdbcTemplate.queryForObject("SELECT CONNECTION_ID()", Number.class);
				holderConnection.set(connectionId.longValue());
				locked.countDown();
				awaitRelease(release);
			}));
			if (!locked.await(HOLDER_ACQUIRE_SECONDS, TimeUnit.SECONDS)) {
				throw new IllegalStateException("owner lock was not acquired before the timeout");
			}
			Future<?> worker = executor.submit(() -> {
				try {
					response.set(serviceCall.call());
				}
				catch (Throwable exception) {
					serviceFailure.set(exception);
				}
				finally {
					serviceFinished.set(true);
				}
			});
			List<LockWait> waits = awaitCorrelatedLock(holderConnection.get(), serviceFinished);
			boolean finishedEarly = serviceFinished.get() || waits.isEmpty();
			long requestingConnection = waits.isEmpty() ? -1L : waits.get(0).requestingConnectionId();
			String isolationLevel = null;
			String isolationState = null;
			if (!finishedEarly) {
				Map<String, Object> isolation = requestingIsolation(requestingConnection);
				isolationLevel = String.valueOf(isolation.get("level"));
				isolationState = String.valueOf(isolation.get("state"));
				finishedEarly = serviceFinished.get();
			}
			release.countDown();
			holder.get(WORKER_JOIN_SECONDS, TimeUnit.SECONDS);
			worker.get(WORKER_JOIN_SECONDS, TimeUnit.SECONDS);
			observation = new LockObservation(finishedEarly, holderConnection.get(), requestingConnection, waits,
					isolationLevel, isolationState, response.get(), serviceFailure.get());
		}
		catch (Throwable exception) {
			failure = exception;
		}
		finally {
			release.countDown();
			try {
				terminate(executor);
			}
			catch (Throwable shutdown) {
				failure = attach(failure, shutdown);
			}
		}
		if (failure != null) {
			rethrow(failure);
		}
		return observation;
	}

	private List<LockWait> awaitCorrelatedLock(long holderConnectionId, AtomicBoolean serviceFinished)
			throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(LOCK_OBSERVE_SECONDS);
		List<LockWait> waits = List.of();
		while (System.nanoTime() < deadline) {
			if (serviceFinished.get()) {
				return List.of();
			}
			waits = correlatedWaits(holderConnectionId);
			if (!waits.isEmpty() && !serviceFinished.get()) {
				long requesting = waits.get(0).requestingConnectionId();
				boolean sameRequester = waits.stream()
						.allMatch(wait -> wait.requestingConnectionId() == requesting);
				if (!sameRequester) {
					throw new IllegalStateException("correlated lock wait identified more than one requesting connection");
				}
				return waits;
			}
			Thread.sleep(LOCK_POLL_MILLIS);
		}
		if (serviceFinished.get() || waits.isEmpty()) {
			throw new IllegalStateException(
					"No correlated users row lock wait was observed for the holder connection");
		}
		return waits;
	}

	private List<LockWait> correlatedWaits(long holderConnectionId) {
		return jdbcTemplate.query(LOCK_WAIT_SQL, (resultSet, row) -> new LockWait(
				resultSet.getString(1),
				resultSet.getString(2),
				resultSet.getString(3),
				resultSet.getString(4),
				resultSet.getLong(5),
				resultSet.getLong(6)), holderConnectionId);
	}

	private Map<String, Object> requestingIsolation(long requestingConnectionId) {
		List<Map<String, Object>> rows = jdbcTemplate.query("""
				SELECT trx_isolation_level AS isolation_level, trx_state
				FROM information_schema.innodb_trx
				WHERE trx_mysql_thread_id = ?
				""", (resultSet, row) -> Map.of(
				"level", resultSet.getString("isolation_level"),
				"state", resultSet.getString("trx_state")), requestingConnectionId);
		if (rows.size() != 1) {
			throw new IllegalStateException(
					"requesting transaction isolation was not visible for the observed lock wait");
		}
		return rows.get(0);
	}

	private <T> RaceResult<T> race(Callable<T> first, Callable<T> second) throws Exception {
		workersTerminated.set(false);
		CyclicBarrier start = new CyclicBarrier(2);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		List<T> successes = Collections.synchronizedList(new ArrayList<>());
		List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());
		AtomicReference<Integer> duplicates = new AtomicReference<>(0);
		Throwable failure = null;
		try {
			Future<?> firstTask = executor.submit(() -> runOne(start, first, successes, duplicates, failures));
			Future<?> secondTask = executor.submit(() -> runOne(start, second, successes, duplicates, failures));
			firstTask.get(RACE_SECONDS, TimeUnit.SECONDS);
			secondTask.get(RACE_SECONDS, TimeUnit.SECONDS);
		}
		catch (Throwable exception) {
			failure = exception;
		}
		finally {
			try {
				terminate(executor);
			}
			catch (Throwable shutdown) {
				failure = attach(failure, shutdown);
			}
		}
		if (failure != null) {
			rethrow(failure);
		}
		return new RaceResult<>(List.copyOf(successes), duplicates.get(), List.copyOf(failures));
	}

	private <T> void runOne(CyclicBarrier start, Callable<T> action, List<T> successes,
			AtomicReference<Integer> duplicates, List<Throwable> failures) {
		try {
			start.await(BARRIER_SECONDS, TimeUnit.SECONDS);
			try {
				successes.add(action.call());
			}
			catch (DuplicateCategoryException exception) {
				duplicates.getAndUpdate(count -> count + 1);
			}
		}
		catch (Throwable exception) {
			failures.add(exception);
		}
	}

	private HttpSnapshot postCategory(String token, String body) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/categories")
				.contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.content(body))
				.andReturn();
		int statusCode = result.getResponse().getStatus();
		if (statusCode != 201 && statusCode != 409) {
			throw new IllegalStateException("Unexpected category status " + statusCode);
		}
		return new HttpSnapshot(statusCode, result.getResponse().getContentAsString(),
				result.getResponse().getHeader(HttpHeaders.LOCATION));
	}

	private void terminate(ExecutorService executor) throws InterruptedException {
		executor.shutdown();
		if (!executor.awaitTermination(SHUTDOWN_SECONDS, TimeUnit.SECONDS)) {
			executor.shutdownNow();
			if (!executor.awaitTermination(SHUTDOWN_NOW_SECONDS, TimeUnit.SECONDS)) {
				workersTerminated.set(false);
				throw new IllegalStateException(
						"concurrency workers did not terminate; fixture cleanup requires investigation");
			}
		}
		workersTerminated.set(true);
	}

	private static void awaitRelease(CountDownLatch release) {
		try {
			if (!release.await(HOLDER_RELEASE_SECONDS, TimeUnit.SECONDS)) {
				throw new IllegalStateException("owner lock was not released before the timeout");
			}
		}
		catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("owner lock holder was interrupted");
		}
	}

	private static Throwable attach(Throwable primary, Throwable extra) {
		if (extra == null) {
			return primary;
		}
		if (primary == null) {
			return extra;
		}
		primary.addSuppressed(extra);
		return primary;
	}

	private static void rethrow(Throwable failure) throws Exception {
		if (failure instanceof Exception exception) {
			throw exception;
		}
		if (failure instanceof Error error) {
			throw error;
		}
		throw new IllegalStateException(failure);
	}

	private static void assertNoSecrets(String body, String token) {
		if (body.contains(PASSWORD) || body.contains(token) || body.contains("eyJ")) {
			throw new AssertionError("response exposed a credential");
		}
	}

	private static boolean ownerLockDataAllows(String lockData, long userId) {
		if (lockData == null || lockData.isBlank()) {
			return true;
		}
		String head = lockData.trim();
		int comma = head.indexOf(',');
		if (comma >= 0) {
			head = head.substring(0, comma).trim();
		}
		if (head.isEmpty() || !head.chars().allMatch(Character::isDigit)) {
			return true;
		}
		try {
			return Long.parseLong(head) == userId;
		}
		catch (NumberFormatException exception) {
			return true;
		}
	}

	private String register(String name) {
		String email = "mysql-category-cc-" + UUID.randomUUID() + "@example.com";
		Fixture fixture = new Fixture(email);
		fixtures.add(fixture);
		UserResponse response = authService.register(new RegisterRequest(name, email, PASSWORD));
		fixture.userId(response.id());
		return email;
	}

	private String login(String email) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
				.andExpect(status().isOk())
				.andReturn();
		return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asString();
	}

	private void requireApprovedDatabase() throws SQLException {
		try (Connection connection = dataSource.getConnection()) {
			String url = connection.getMetaData().getURL();
			if (connection.getMetaData().getDatabaseProductName() == null
					|| !connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT).contains("mysql")) {
				throw new IllegalStateException("Category MySQL integration tests refuse a non-MySQL connection");
			}
			if (!APPROVED_DATABASE.equals(connection.getCatalog()) || url == null
					|| !url.startsWith(MySqlCategoryIntegrationSafetyInitializer.APPROVED_URL)) {
				throw new IllegalStateException(
						"Category MySQL integration tests refuse any database other than expense_tracker_category_it");
			}
		}
		String selected = jdbcTemplate.queryForObject("SELECT DATABASE()", String.class);
		if (!APPROVED_DATABASE.equals(selected)) {
			throw new IllegalStateException(
					"Category MySQL integration tests refuse any database other than expense_tracker_category_it");
		}
	}

	private CategorySnapshot snapshot(long id) {
		Map<String, Object> row = jdbcTemplate.queryForMap("""
				SELECT id, name, type, description, user_id, created_at, updated_at
				FROM categories WHERE id = ?
				""", id);
		return new CategorySnapshot(longValue(row.get("id")), String.valueOf(row.get("name")),
				String.valueOf(row.get("type")), row.get("description") == null ? null : String.valueOf(row.get("description")),
				longValue(row.get("user_id")), timestamp(row.get("created_at")), timestamp(row.get("updated_at")));
	}

	private void assertUnchanged(CategorySnapshot current, CategorySnapshot original, int precision) {
		assertThat(current.id()).isEqualTo(original.id());
		assertThat(current.name()).isEqualTo(original.name());
		assertThat(current.type()).isEqualTo(original.type());
		assertThat(current.description()).isEqualTo(original.description());
		assertThat(current.userId()).isEqualTo(original.userId());
		assertSameMoment(current.createdAt(), original.createdAt(), precision);
		assertSameMoment(current.updatedAt(), original.updatedAt(), precision);
	}

	private void assertSameMoment(LocalDateTime current, LocalDateTime original, int precision) {
		assertThat(floor(current, precision)).isEqualTo(floor(original, precision));
	}

	private int datetimePrecision() {
		Number precision = jdbcTemplate.queryForObject("""
				SELECT DATETIME_PRECISION FROM information_schema.COLUMNS
				WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'categories' AND COLUMN_NAME = 'created_at'
				""", Number.class);
		return precision.intValue();
	}

	private int categoryCount(String email) {
		return count("categories", userId(email));
	}

	private int count(String table, long userId) {
		String sql = switch (table) {
			case "categories" -> "SELECT COUNT(*) FROM categories WHERE user_id = ?";
			case "transactions" -> "SELECT COUNT(*) FROM transactions WHERE user_id = ?";
			default -> throw new IllegalArgumentException("Unsupported fixture count");
		};
		Number count = jdbcTemplate.queryForObject(sql, Number.class, userId);
		return count == null ? 0 : count.intValue();
	}

	private List<Long> ids(String email) {
		return jdbcTemplate.query("SELECT id FROM categories WHERE user_id = ?",
				(resultSet, row) -> resultSet.getLong(1), userId(email));
	}

	private long userId(String email) {
		return fixtures.stream().filter(fixture -> fixture.email().equals(email)).findFirst().orElseThrow().userId();
	}

	private static long longValue(Object value) {
		return ((Number) value).longValue();
	}

	private static LocalDateTime timestamp(Object value) {
		if (value instanceof LocalDateTime dateTime) {
			return dateTime;
		}
		if (value instanceof java.sql.Timestamp timestamp) {
			return timestamp.toLocalDateTime();
		}
		throw new IllegalStateException("Unexpected timestamp type");
	}

	private static LocalDateTime floor(LocalDateTime value, int precision) {
		int safe = Math.max(0, Math.min(precision, 9));
		if (safe == 0) {
			return value.truncatedTo(ChronoUnit.SECONDS);
		}
		int factor = (int) Math.pow(10, 9 - safe);
		return value.withNano((value.getNano() / factor) * factor);
	}

	private static final class Fixture {

		private final String email;

		private Long userId;

		private Fixture(String email) {
			this.email = email;
		}

		private String email() {
			return email;
		}

		private Long userId() {
			return userId;
		}

		private void userId(Long userId) {
			this.userId = userId;
		}

	}

	private record RaceResult<T>(List<T> successes, int duplicates, List<Throwable> failures) {
	}

	private record OwnedCategory(String email, CategoryResponse response) {
	}

	private record Attempt(String operation, CategoryResponse response) {
	}

	private record HttpSnapshot(int status, String body, String location) {
	}

	private record CategorySnapshot(long id, String name, String type, String description, long userId,
			LocalDateTime createdAt, LocalDateTime updatedAt) {
	}

	private record LockWait(String requestingTransactionId, String requestingLockData, String blockingTransactionId,
			String blockingLockData, long blockingConnectionId, long requestingConnectionId) {
	}

	private record LockObservation(boolean finishedBeforeLockWait, long holderConnectionId, long requestingConnectionId,
			List<LockWait> waits, String isolationLevel, String isolationState, CategoryResponse response,
			Throwable serviceFailure) {
	}

}
