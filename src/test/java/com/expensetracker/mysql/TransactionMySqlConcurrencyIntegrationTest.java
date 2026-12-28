package com.expensetracker.mysql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javax.sql.DataSource;

import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.ClassUtils;

import com.expensetracker.dto.request.CategoryCreateRequest;
import com.expensetracker.dto.request.CategoryUpdateRequest;
import com.expensetracker.dto.request.LoginRequest;
import com.expensetracker.dto.request.RegisterRequest;
import com.expensetracker.dto.request.TransactionRequest;
import com.expensetracker.dto.response.CategoryResponse;
import com.expensetracker.dto.response.TransactionResponse;
import com.expensetracker.dto.response.UserResponse;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.exception.CategoryInUseException;
import com.expensetracker.exception.CategoryNotFoundException;
import com.expensetracker.exception.TransactionNotFoundException;
import com.expensetracker.exception.TransactionTypeMismatchException;
import com.expensetracker.repository.TransactionRepository;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.service.AuthService;
import com.expensetracker.service.CategoryService;
import com.expensetracker.service.TransactionService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql-transaction-it")
@ContextConfiguration(initializers = MySqlTransactionIntegrationSafetyInitializer.class)
@Import(TransactionMySqlConcurrencyIntegrationTest.RepositoryProbeConfiguration.class)
@EnabledIfEnvironmentVariable(named = "MYSQL_TRANSACTION_IT", matches = "true")
@Timeout(90)
class TransactionMySqlConcurrencyIntegrationTest {

	private static final String APPROVED_DATABASE = "expense_tracker_transaction_it";

	private static final String EMAIL_PREFIX = "phase5-mysql-cc-";

	private static final String PASSWORD = "Password1!";

	private static final LocalDate TX_DATE = LocalDate.of(2026, 12, 16);

	/*
	 * Timeout hierarchy for local MySQL integration:
	 * holder acquire 5s; barrier 10s; lock observe 10s; worker 15s;
	 * holder release 40s covers acquire + observe + independent-owner completion
	 * (5 + 10 + 15 = 30s) with a 10s margin; holder transaction 55s covers
	 * acquire + release with a 10s margin; executor shutdown 5s + 5s;
	 * JUnit 90s covers the CC11 intended budget
	 * (5 + 10 + 15 + 15 + 15 + 10 = 70s) with a 20s margin.
	 */
	private static final int BARRIER_SECONDS = 10;

	private static final int WORKER_SECONDS = 15;

	private static final int LOCK_OBSERVE_SECONDS = 10;

	private static final int LOCK_POLL_MILLIS = 50;

	private static final int HOLDER_ACQUIRE_SECONDS = 5;

	private static final int HOLDER_RELEASE_SECONDS = 40;

	private static final int SHUTDOWN_SECONDS = 5;

	private static final int HOLDER_TRANSACTION_SECONDS = 55;

	private static final String FORCED_UPDATE_FAILURE = "forced update failure after saveAndFlush";

	private static final ThreadLocal<OwnerLockObservation> OWNER_LOCK_OBSERVATION = new ThreadLocal<>();

	private static final ThreadLocal<SaveAndFlushObservation> SAVE_AND_FLUSH_OBSERVATION = new ThreadLocal<>();

	private static final MethodInterceptor REPOSITORY_PROBE_INTERCEPTOR = new DelegatingRepositoryInterceptor();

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
	private TransactionService transactionService;

	@Autowired
	private CategoryService categoryService;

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
		clearRepositoryProbes();
		requireApprovedDatabase();
		List<Fixture> pending = List.copyOf(fixtures);
		transactionTemplate.executeWithoutResult(status -> {
			for (Fixture fixture : pending) {
				if (fixture.userId() != null) {
					jdbcTemplate.update("DELETE FROM transactions WHERE user_id = ?", fixture.userId());
				}
			}
			for (Fixture fixture : pending) {
				if (fixture.userId() != null) {
					jdbcTemplate.update("DELETE FROM categories WHERE user_id = ?", fixture.userId());
					jdbcTemplate.update("DELETE FROM users WHERE id = ?", fixture.userId());
				}
			}
		});
		for (Fixture fixture : pending) {
			assertThat(userRepository.findByEmail(fixture.email())).isEmpty();
			if (fixture.userId() != null) {
				assertThat(countByUser("transactions", fixture.userId())).isZero();
				assertThat(countByUser("categories", fixture.userId())).isZero();
				assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users WHERE id = ?", Integer.class,
						fixture.userId())).isZero();
			}
		}
		fixtures.clear();
	}

	@Test
	void cc01_createTransactionVersusCategoryDeletion() throws Exception {
		Owner createFirstOwner = registerOwner();
		long sequentialCreateFirst = createCategory(createFirstOwner, "FoodA", TransactionType.EXPENSE);
		CallResult<TransactionResponse> created = succeed(
				() -> createExpense(createFirstOwner, sequentialCreateFirst, "11.00", "Lunch"));
		CallResult<Void> blockedDelete = fail(
				() -> categoryService.deleteCategory(createFirstOwner.email(), sequentialCreateFirst));
		assertThat(blockedDelete.error()).isInstanceOf(CategoryInUseException.class);
		assertThat(categoryExists(sequentialCreateFirst)).isTrue();
		assertThat(referenceCount(sequentialCreateFirst)).isEqualTo(1);
		assertThat(transactionCount(createFirstOwner.userId())).isEqualTo(1);
		assertPersistedTransaction(created.value().id(), createFirstOwner.userId(), sequentialCreateFirst, "11.00",
				"EXPENSE", "Lunch", TX_DATE);
		assertConsistentReferences(createFirstOwner.userId());

		Owner deleteFirstOwner = registerOwner();
		long sequentialDeleteFirst = createCategory(deleteFirstOwner, "FoodB", TransactionType.EXPENSE);
		succeed(() -> categoryService.deleteCategory(deleteFirstOwner.email(), sequentialDeleteFirst));
		CallResult<TransactionResponse> missing = fail(
				() -> createExpense(deleteFirstOwner, sequentialDeleteFirst, "12.00", "Dinner"));
		assertThat(missing.error()).isInstanceOf(CategoryNotFoundException.class);
		assertThat(categoryExists(sequentialDeleteFirst)).isFalse();
		assertThat(referenceCount(sequentialDeleteFirst)).isZero();
		assertThat(transactionCount(deleteFirstOwner.userId())).isZero();
		assertConsistentReferences(deleteFirstOwner.userId());

		Owner racedOwner = registerOwner();
		long racedCategory = createCategory(racedOwner, "FoodC", TransactionType.EXPENSE);
		RacePair<TransactionResponse, Void> race = race(
				() -> createExpense(racedOwner, racedCategory, "13.00", "Snack"),
				() -> {
					categoryService.deleteCategory(racedOwner.email(), racedCategory);
					return null;
				});
		assertCreateVersusCategoryDelete(racedOwner, racedCategory, race);
		if (race.first().succeeded()) {
			assertPersistedTransaction(race.first().value().id(), racedOwner.userId(), racedCategory, "13.00", "EXPENSE",
					"Snack", TX_DATE);
		}
		assertConsistentReferences(racedOwner.userId());
	}

	@Test
	void cc02_createTransactionVersusCategoryTypeChange() throws Exception {
		Owner owner = registerOwner();
		long sequentialCreateFirst = createCategory(owner, "FoodA", TransactionType.EXPENSE);
		succeed(() -> createExpense(owner, sequentialCreateFirst, "11.00", "Lunch"));
		CallResult<CategoryResponse> blockedType = fail(() -> categoryService.updateCategory(owner.email(),
				sequentialCreateFirst, new CategoryUpdateRequest("FoodA", TransactionType.INCOME, null)));
		assertThat(blockedType.error()).isInstanceOf(CategoryInUseException.class);
		assertThat(categoryType(sequentialCreateFirst)).isEqualTo("EXPENSE");

		long sequentialTypeFirst = createCategory(owner, "FoodB", TransactionType.EXPENSE);
		succeed(() -> categoryService.updateCategory(owner.email(), sequentialTypeFirst,
				new CategoryUpdateRequest("FoodB", TransactionType.INCOME, null)));
		CallResult<TransactionResponse> mismatch = fail(
				() -> createExpense(owner, sequentialTypeFirst, "12.00", "Dinner"));
		assertThat(mismatch.error()).isInstanceOf(TransactionTypeMismatchException.class);
		assertThat(categoryType(sequentialTypeFirst)).isEqualTo("INCOME");
		assertThat(referenceCount(sequentialTypeFirst)).isZero();

		long racedCategory = createCategory(owner, "FoodC", TransactionType.EXPENSE);
		RacePair<TransactionResponse, CategoryResponse> race = race(
				() -> createExpense(owner, racedCategory, "13.00", "Snack"),
				() -> categoryService.updateCategory(owner.email(), racedCategory,
						new CategoryUpdateRequest("FoodC", TransactionType.INCOME, null)));
		if (race.first().succeeded()) {
			assertThat(race.second().error()).isInstanceOf(CategoryInUseException.class);
			assertThat(categoryType(racedCategory)).isEqualTo("EXPENSE");
			assertThat(transactionType(race.first().value().id())).isEqualTo("EXPENSE");
			assertThat(referenceCount(racedCategory)).isEqualTo(1);
		}
		else {
			assertThat(race.second().succeeded()).isTrue();
			assertThat(race.first().error()).isInstanceOf(TransactionTypeMismatchException.class);
			assertThat(categoryType(racedCategory)).isEqualTo("INCOME");
			assertThat(referenceCount(racedCategory)).isZero();
		}
		assertConsistentReferences(owner.userId());
	}

	@Test
	void cc03_reassignmentVersusDestinationDeletion() throws Exception {
		Owner reassignFirstOwner = registerOwner();
		assertReassignmentVersusDestinationDeletion(reassignFirstOwner, true);
		Owner deleteFirstOwner = registerOwner();
		assertReassignmentVersusDestinationDeletion(deleteFirstOwner, false);
		Owner racedOwner = registerOwner();
		long source = createCategory(racedOwner, "Food", TransactionType.EXPENSE);
		long destination = createCategory(racedOwner, "Travel", TransactionType.EXPENSE);
		TransactionResponse created = createExpense(racedOwner, source, "21.00", "Taxi");
		RacePair<TransactionResponse, Void> race = race(
				() -> transactionService.updateTransaction(racedOwner.email(), created.id(),
						request("21.00", TransactionType.EXPENSE, "Taxi", TX_DATE, destination)),
				() -> {
					categoryService.deleteCategory(racedOwner.email(), destination);
					return null;
				});
		assertReassignmentVersusDeleteOutcome(racedOwner, created, source, destination, race);
		assertConsistentReferences(racedOwner.userId());
	}

	@Test
	void cc04_reassignmentVersusDestinationTypeChange() throws Exception {
		Owner reassignFirstOwner = registerOwner();
		assertReassignmentVersusDestinationTypeChange(reassignFirstOwner, true);
		Owner typeChangeFirstOwner = registerOwner();
		assertReassignmentVersusDestinationTypeChange(typeChangeFirstOwner, false);
		Owner racedOwner = registerOwner();
		long source = createCategory(racedOwner, "Food", TransactionType.EXPENSE);
		long destination = createCategory(racedOwner, "Travel", TransactionType.EXPENSE);
		TransactionResponse created = createExpense(racedOwner, source, "22.00", "Bus");
		RacePair<TransactionResponse, CategoryResponse> race = race(
				() -> transactionService.updateTransaction(racedOwner.email(), created.id(),
						request("22.00", TransactionType.EXPENSE, "Bus", TX_DATE, destination)),
				() -> categoryService.updateCategory(racedOwner.email(), destination,
						new CategoryUpdateRequest("Travel", TransactionType.INCOME, null)));
		if (race.first().succeeded()) {
			assertThat(race.second().error()).isInstanceOf(CategoryInUseException.class);
			assertThat(transactionCategory(created.id())).isEqualTo(destination);
			assertThat(transactionType(created.id())).isEqualTo("EXPENSE");
			assertThat(categoryType(destination)).isEqualTo("EXPENSE");
		}
		else {
			assertThat(race.second().succeeded()).isTrue();
			assertThat(race.first().error()).isInstanceOf(TransactionTypeMismatchException.class);
			assertThat(transactionCategory(created.id())).isEqualTo(source);
			assertThat(transactionAmount(created.id())).isEqualByComparingTo("22.00");
			assertThat(categoryType(destination)).isEqualTo("INCOME");
		}
		assertThat(transactionCount(racedOwner.userId())).isEqualTo(1);
		assertConsistentReferences(racedOwner.userId());
	}

	@Test
	void cc05_deleteLastTransactionVersusCategoryDeletion() throws Exception {
		Owner owner = registerOwner();
		long sequentialCategory = createCategory(owner, "FoodA", TransactionType.EXPENSE);
		TransactionResponse sequentialTx = createExpense(owner, sequentialCategory, "14.00", "Lunch");
		succeed(() -> transactionService.deleteTransaction(owner.email(), sequentialTx.id()));
		succeed(() -> categoryService.deleteCategory(owner.email(), sequentialCategory));
		assertThat(transactionExists(sequentialTx.id())).isFalse();
		assertThat(categoryExists(sequentialCategory)).isFalse();

		long blockedCategory = createCategory(owner, "FoodB", TransactionType.EXPENSE);
		TransactionResponse blockedTx = createExpense(owner, blockedCategory, "15.00", "Dinner");
		CallResult<Void> blocked = fail(() -> categoryService.deleteCategory(owner.email(), blockedCategory));
		assertThat(blocked.error()).isInstanceOf(CategoryInUseException.class);
		succeed(() -> transactionService.deleteTransaction(owner.email(), blockedTx.id()));
		succeed(() -> categoryService.deleteCategory(owner.email(), blockedCategory));
		assertThat(categoryExists(blockedCategory)).isFalse();

		long racedCategory = createCategory(owner, "FoodC", TransactionType.EXPENSE);
		TransactionResponse racedTx = createExpense(owner, racedCategory, "16.00", "Snack");
		RacePair<Void, Void> race = race(
				() -> {
					transactionService.deleteTransaction(owner.email(), racedTx.id());
					return null;
				},
				() -> {
					categoryService.deleteCategory(owner.email(), racedCategory);
					return null;
				});
		assertThat(race.first().succeeded()).isTrue();
		assertThat(transactionExists(racedTx.id())).isFalse();
		if (race.second().succeeded()) {
			assertThat(categoryExists(racedCategory)).isFalse();
		}
		else {
			assertThat(race.second().error()).isInstanceOf(CategoryInUseException.class);
			assertThat(categoryExists(racedCategory)).isTrue();
			assertThat(referenceCount(racedCategory)).isZero();
			succeed(() -> categoryService.deleteCategory(owner.email(), racedCategory));
			assertThat(categoryExists(racedCategory)).isFalse();
		}
	}

	@Test
	void cc06_deleteLastTransactionVersusCategoryTypeChange() throws Exception {
		Owner owner = registerOwner();
		long sequentialCategory = createCategory(owner, "FoodA", TransactionType.EXPENSE);
		TransactionResponse sequentialTx = createExpense(owner, sequentialCategory, "14.00", "Lunch");
		succeed(() -> transactionService.deleteTransaction(owner.email(), sequentialTx.id()));
		succeed(() -> categoryService.updateCategory(owner.email(), sequentialCategory,
				new CategoryUpdateRequest("FoodA", TransactionType.INCOME, null)));
		assertThat(categoryType(sequentialCategory)).isEqualTo("INCOME");

		long blockedCategory = createCategory(owner, "FoodB", TransactionType.EXPENSE);
		TransactionResponse blockedTx = createExpense(owner, blockedCategory, "15.00", "Dinner");
		CallResult<CategoryResponse> blocked = fail(() -> categoryService.updateCategory(owner.email(), blockedCategory,
				new CategoryUpdateRequest("FoodB", TransactionType.INCOME, null)));
		assertThat(blocked.error()).isInstanceOf(CategoryInUseException.class);
		succeed(() -> transactionService.deleteTransaction(owner.email(), blockedTx.id()));
		succeed(() -> categoryService.updateCategory(owner.email(), blockedCategory,
				new CategoryUpdateRequest("FoodB", TransactionType.INCOME, null)));
		assertThat(categoryType(blockedCategory)).isEqualTo("INCOME");
		assertThat(referenceCount(blockedCategory)).isZero();

		long racedCategory = createCategory(owner, "FoodC", TransactionType.EXPENSE);
		TransactionResponse racedTx = createExpense(owner, racedCategory, "16.00", "Snack");
		RacePair<Void, CategoryResponse> race = race(
				() -> {
					transactionService.deleteTransaction(owner.email(), racedTx.id());
					return null;
				},
				() -> categoryService.updateCategory(owner.email(), racedCategory,
						new CategoryUpdateRequest("FoodC", TransactionType.INCOME, null)));
		assertThat(race.first().succeeded()).isTrue();
		assertThat(transactionExists(racedTx.id())).isFalse();
		assertThat(referenceCount(racedCategory)).isZero();
		if (race.second().succeeded()) {
			assertThat(categoryType(racedCategory)).isEqualTo("INCOME");
		}
		else {
			assertThat(race.second().error()).isInstanceOf(CategoryInUseException.class);
			assertThat(categoryType(racedCategory)).isEqualTo("EXPENSE");
			succeed(() -> categoryService.updateCategory(owner.email(), racedCategory,
					new CategoryUpdateRequest("FoodC", TransactionType.INCOME, null)));
			assertThat(categoryType(racedCategory)).isEqualTo("INCOME");
		}
	}

	@Test
	void cc07_concurrentIdenticalTransactionCreations() throws Exception {
		Owner owner = registerOwner();
		long categoryId = createCategory(owner, "Food", TransactionType.EXPENSE);
		RacePair<TransactionResponse, TransactionResponse> race = race(
				() -> createExpense(owner, categoryId, "25.50", "Lunch"),
				() -> createExpense(owner, categoryId, "25.50", "Lunch"));
		assertThat(race.first().succeeded()).isTrue();
		assertThat(race.second().succeeded()).isTrue();
		assertThat(race.first().value().id()).isNotEqualTo(race.second().value().id());
		assertThat(transactionCount(owner.userId())).isEqualTo(2);
		assertPersistedTransaction(race.first().value().id(), owner.userId(), categoryId, "25.50", "EXPENSE", "Lunch",
				TX_DATE);
		assertPersistedTransaction(race.second().value().id(), owner.userId(), categoryId, "25.50", "EXPENSE", "Lunch",
				TX_DATE);
		assertConsistentReferences(owner.userId());
	}

	@Test
	void cc08_concurrentUpdatesToSameTransaction() throws Exception {
		Owner owner = registerOwner();
		long food = createCategory(owner, "Food", TransactionType.EXPENSE);
		long travel = createCategory(owner, "Travel", TransactionType.EXPENSE);
		TransactionResponse created = createExpense(owner, food, "25.50", "Lunch");
		LocalDateTime createdAt = transactionTimestamp(created.id(), "created_at");
		TransactionRequest firstUpdate = request("40.00", TransactionType.EXPENSE, "Dinner", LocalDate.of(2026, 12, 18),
				travel);
		TransactionRequest secondUpdate = request("18.25", TransactionType.EXPENSE, "Breakfast",
				LocalDate.of(2026, 12, 11), food);
		RacePair<TransactionResponse, TransactionResponse> race = race(
				() -> transactionService.updateTransaction(owner.email(), created.id(), firstUpdate),
				() -> transactionService.updateTransaction(owner.email(), created.id(), secondUpdate));
		assertThat(race.first().succeeded()).isTrue();
		assertThat(race.second().succeeded()).isTrue();
		assertThat(race.first().value().id()).isEqualTo(created.id());
		assertThat(race.second().value().id()).isEqualTo(created.id());
		assertCompleteUpdate(race.first().value(), firstUpdate, travel, "Travel");
		assertCompleteUpdate(race.second().value(), secondUpdate, food, "Food");
		Map<String, Object> stored = transactionRow(created.id());
		boolean matchesFirst = matchesRequest(stored, firstUpdate, travel);
		boolean matchesSecond = matchesRequest(stored, secondUpdate, food);
		assertThat(matchesFirst || matchesSecond).isTrue();
		assertThat(matchesFirst && matchesSecond).isFalse();
		assertThat(stored.get("user_id")).isEqualTo(owner.userId());
		assertThat(transactionTimestamp(created.id(), "created_at")).isEqualTo(createdAt);
		assertThat(transactionCount(owner.userId())).isEqualTo(1);
		assertConsistentReferences(owner.userId());
	}

	@Test
	void cc09_concurrentUpdateVersusDeletion() throws Exception {
		Owner owner = registerOwner();
		long food = createCategory(owner, "Food", TransactionType.EXPENSE);
		long travel = createCategory(owner, "Travel", TransactionType.EXPENSE);
		TransactionResponse sequential = createExpense(owner, food, "25.50", "Lunch");
		succeed(() -> transactionService.updateTransaction(owner.email(), sequential.id(),
				request("30.00", TransactionType.EXPENSE, "Dinner", TX_DATE, travel)));
		succeed(() -> transactionService.deleteTransaction(owner.email(), sequential.id()));
		assertThat(transactionExists(sequential.id())).isFalse();

		TransactionResponse deletedFirst = createExpense(owner, food, "25.50", "Lunch");
		succeed(() -> transactionService.deleteTransaction(owner.email(), deletedFirst.id()));
		CallResult<TransactionResponse> missing = fail(() -> transactionService.updateTransaction(owner.email(),
				deletedFirst.id(), request("30.00", TransactionType.EXPENSE, "Dinner", TX_DATE, travel)));
		assertThat(missing.error()).isInstanceOf(TransactionNotFoundException.class);

		TransactionResponse raced = createExpense(owner, food, "25.50", "Lunch");
		RacePair<TransactionResponse, Void> race = race(
				() -> transactionService.updateTransaction(owner.email(), raced.id(),
						request("30.00", TransactionType.EXPENSE, "Dinner", TX_DATE, travel)),
				() -> {
					transactionService.deleteTransaction(owner.email(), raced.id());
					return null;
				});
		assertThat(race.second().succeeded()).isTrue();
		if (!race.first().succeeded()) {
			assertThat(race.first().error()).isInstanceOf(TransactionNotFoundException.class);
		}
		assertThat(transactionExists(raced.id())).isFalse();
		assertThat(transactionCount(owner.userId())).isZero();
		assertThat(categoryType(food)).isEqualTo("EXPENSE");
		assertThat(categoryType(travel)).isEqualTo("EXPENSE");
	}

	@Test
	void cc10_oppositeCategoryReassignments() throws Exception {
		Owner owner = registerOwner();
		long categoryA = createCategory(owner, "Food", TransactionType.EXPENSE);
		long categoryB = createCategory(owner, "Travel", TransactionType.EXPENSE);
		TransactionResponse transactionA = createExpense(owner, categoryA, "10.00", "A");
		TransactionResponse transactionB = createExpense(owner, categoryB, "20.00", "B");
		RacePair<TransactionResponse, TransactionResponse> race = race(
				() -> transactionService.updateTransaction(owner.email(), transactionA.id(),
						request("10.00", TransactionType.EXPENSE, "A", TX_DATE, categoryB)),
				() -> transactionService.updateTransaction(owner.email(), transactionB.id(),
						request("20.00", TransactionType.EXPENSE, "B", TX_DATE, categoryA)));
		assertThat(race.first().succeeded()).isTrue();
		assertThat(race.second().succeeded()).isTrue();
		assertThat(transactionCategory(transactionA.id())).isEqualTo(categoryB);
		assertThat(transactionCategory(transactionB.id())).isEqualTo(categoryA);
		assertThat(transactionRow(transactionA.id()).get("user_id")).isEqualTo(owner.userId());
		assertThat(transactionRow(transactionB.id()).get("user_id")).isEqualTo(owner.userId());
		assertThat(transactionType(transactionA.id())).isEqualTo("EXPENSE");
		assertThat(transactionType(transactionB.id())).isEqualTo("EXPENSE");
		assertThat(transactionCount(owner.userId())).isEqualTo(2);
		assertConsistentReferences(owner.userId());
	}

	@Test
	void cc11_independentOwnerOperations() throws Exception {
		Owner ownerA = registerOwner();
		Owner ownerB = registerOwner();
		long categoryA = createCategory(ownerA, "Food", TransactionType.EXPENSE);
		long categoryB = createCategory(ownerB, "Food", TransactionType.EXPENSE);
		workersTerminated.set(false);
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		AtomicBoolean ownerAFinished = new AtomicBoolean();
		AtomicReference<TransactionResponse> ownerAResponse = new AtomicReference<>();
		AtomicReference<Throwable> ownerAFailure = new AtomicReference<>();
		AtomicReference<Long> holderConnection = new AtomicReference<>();
		ExecutorService executor = Executors.newFixedThreadPool(3);
		TransactionTemplate holderTransaction = new TransactionTemplate(transactionManager);
		holderTransaction.setTimeout(HOLDER_TRANSACTION_SECONDS);
		Throwable failure = null;
		try {
			Future<?> holder = executor.submit(() -> holderTransaction.executeWithoutResult(status -> {
				userRepository.findByEmailForUpdate(ownerA.email()).orElseThrow();
				Number connectionId = jdbcTemplate.queryForObject("SELECT CONNECTION_ID()", Number.class);
				holderConnection.set(connectionId.longValue());
				locked.countDown();
				awaitRelease(release);
			}));
			if (!locked.await(HOLDER_ACQUIRE_SECONDS, TimeUnit.SECONDS)) {
				throw new IllegalStateException("owner A lock was not acquired before the timeout");
			}
			Future<?> workerA = executor.submit(() -> {
				try {
					ownerAResponse.set(createExpense(ownerA, categoryA, "11.00", "A"));
				}
				catch (Throwable exception) {
					ownerAFailure.set(exception);
				}
				finally {
					ownerAFinished.set(true);
				}
			});
			List<LockWait> waits = awaitCorrelatedLock(holderConnection.get(), ownerAFinished);
			assertThat(waits).isNotEmpty();
			assertThat(ownerAFinished.get()).isFalse();
			Future<TransactionResponse> workerB = executor.submit(() -> createExpense(ownerB, categoryB, "22.00", "B"));
			TransactionResponse ownerBCreated = workerB.get(WORKER_SECONDS, TimeUnit.SECONDS);
			assertThat(ownerAFinished.get()).isFalse();
			assertThat(ownerBCreated.amount()).isEqualByComparingTo("22.00");
			release.countDown();
			holder.get(WORKER_SECONDS, TimeUnit.SECONDS);
			workerA.get(WORKER_SECONDS, TimeUnit.SECONDS);
			assertThat(ownerAFailure.get()).isNull();
			assertThat(ownerAResponse.get()).isNotNull();
			assertPersistedTransaction(ownerAResponse.get().id(), ownerA.userId(), categoryA, "11.00", "EXPENSE", "A",
					TX_DATE);
			assertPersistedTransaction(ownerBCreated.id(), ownerB.userId(), categoryB, "22.00", "EXPENSE", "B", TX_DATE);
			assertThat(transactionCount(ownerA.userId())).isEqualTo(1);
			assertThat(transactionCount(ownerB.userId())).isEqualTo(1);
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
			restoreInterrupt(failure);
			rethrow(failure);
		}
	}

	@Test
	void cc12_actualPessimisticOwnerLockContention() throws Exception {
		Owner owner = registerOwner();
		long categoryId = createCategory(owner, "Food", TransactionType.EXPENSE);
		workersTerminated.set(false);
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		AtomicBoolean serviceFinished = new AtomicBoolean();
		AtomicReference<TransactionResponse> response = new AtomicReference<>();
		AtomicReference<Throwable> serviceFailure = new AtomicReference<>();
		AtomicReference<Long> holderConnection = new AtomicReference<>();
		ExecutorService executor = Executors.newFixedThreadPool(2);
		TransactionTemplate holderTransaction = new TransactionTemplate(transactionManager);
		holderTransaction.setTimeout(HOLDER_TRANSACTION_SECONDS);
		Throwable failure = null;
		try {
			Future<?> holder = executor.submit(() -> holderTransaction.executeWithoutResult(status -> {
				userRepository.findByEmailForUpdate(owner.email()).orElseThrow();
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
					response.set(createExpense(owner, categoryId, "19.00", "Locked"));
				}
				catch (Throwable exception) {
					serviceFailure.set(exception);
				}
				finally {
					serviceFinished.set(true);
				}
			});
			List<LockWait> waits = awaitCorrelatedLock(holderConnection.get(), serviceFinished);
			assertThat(waits).isNotEmpty();
			assertThat(serviceFinished.get()).isFalse();
			assertThat(worker.isDone()).isFalse();
			release.countDown();
			holder.get(WORKER_SECONDS, TimeUnit.SECONDS);
			worker.get(WORKER_SECONDS, TimeUnit.SECONDS);
			assertThat(serviceFailure.get()).isNull();
			assertThat(response.get()).isNotNull();
			assertPersistedTransaction(response.get().id(), owner.userId(), categoryId, "19.00", "EXPENSE", "Locked",
					TX_DATE);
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
			restoreInterrupt(failure);
			rethrow(failure);
		}
	}

	@Test
	void cc13_actualReadCommittedServiceIsolation() {
		Owner owner = registerOwner();
		long food = createCategory(owner, "Food", TransactionType.EXPENSE);
		long travel = createCategory(owner, "Travel", TransactionType.EXPENSE);
		List<String> observed = new ArrayList<>();
		OWNER_LOCK_OBSERVATION.set(() -> {
			assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
			assertTransactionBoundConnection();
			String isolation = jdbcTemplate.queryForObject("SELECT @@session.transaction_isolation", String.class);
			observed.add(isolation);
		});
		try {
			TransactionResponse created = createExpense(owner, food, "25.50", "Lunch");
			transactionService.updateTransaction(owner.email(), created.id(),
					request("30.00", TransactionType.EXPENSE, "Dinner", TX_DATE, travel));
			transactionService.deleteTransaction(owner.email(), created.id());
			categoryService.createCategory(owner.email(),
					new CategoryCreateRequest("Salary", TransactionType.INCOME, null));
		}
		finally {
			OWNER_LOCK_OBSERVATION.remove();
		}

		assertThat(observed).hasSize(4);
		assertThat(observed).containsOnly("READ-COMMITTED");
	}

	@Test
	void cc14_failedUpdateRollback() {
		Owner owner = registerOwner();
		long food = createCategory(owner, "Food", TransactionType.EXPENSE);
		long travel = createCategory(owner, "Travel", TransactionType.EXPENSE);
		Owner other = registerOwner();
		long foreign = createCategory(other, "Food", TransactionType.EXPENSE);
		TransactionResponse created = transactionService.createTransaction(owner.email(),
				request("25.50", TransactionType.EXPENSE, "Lunch", TX_DATE, food));
		Map<String, Object> original = transactionRow(created.id());

		CallResult<TransactionResponse> foreignUpdate = fail(() -> transactionService.updateTransaction(owner.email(),
				created.id(), request("99.00", TransactionType.EXPENSE, "Changed", LocalDate.of(2026, 12, 18), foreign)));
		assertThat(foreignUpdate.error()).isInstanceOf(CategoryNotFoundException.class);
		assertUnchanged(created.id(), original);

		CallResult<TransactionResponse> mismatch = fail(() -> transactionService.updateTransaction(owner.email(),
				created.id(), request("99.00", TransactionType.INCOME, "Changed", TX_DATE, food)));
		assertThat(mismatch.error()).isInstanceOf(TransactionTypeMismatchException.class);
		assertUnchanged(created.id(), original);

		AtomicBoolean flushed = new AtomicBoolean();
		AtomicBoolean observedAfterFlush = new AtomicBoolean();
		SAVE_AND_FLUSH_OBSERVATION.set(() -> {
			assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
			assertTransactionBoundConnection();
			assertThat(transactionAmount(created.id())).isEqualByComparingTo("99.00");
			assertThat(transactionCategory(created.id())).isEqualTo(travel);
			observedAfterFlush.set(true);
			flushed.set(true);
			throw new IllegalStateException(FORCED_UPDATE_FAILURE);
		});
		try {
			CallResult<TransactionResponse> injected = fail(() -> transactionService.updateTransaction(owner.email(),
					created.id(),
					request("99.00", TransactionType.EXPENSE, "Changed", LocalDate.of(2026, 12, 18), travel)));
			assertThat(injected.error()).isInstanceOf(IllegalStateException.class).hasMessage(FORCED_UPDATE_FAILURE);
			assertThat(flushed.get()).isTrue();
			assertThat(observedAfterFlush.get()).isTrue();
			assertUnchanged(created.id(), original);
			assertThat(transactionCount(owner.userId())).isEqualTo(1);
		}
		finally {
			SAVE_AND_FLUSH_OBSERVATION.remove();
		}
	}

	@Test
	void cc15_concurrentAuthenticatedApiRequests() throws Exception {
		Owner sequentialOwner = registerOwner();
		String sequentialToken = login(sequentialOwner.email());
		long sequentialCategory = createCategory(sequentialOwner, "FoodA", TransactionType.EXPENSE);
		HttpSnapshot createdFirst = postTransaction(sequentialToken, sequentialCategory, "14.00", "Lunch");
		HttpSnapshot conflict = deleteCategory(sequentialToken, sequentialCategory);
		assertThat(createdFirst.status()).isEqualTo(201);
		assertThat(conflict.status()).isEqualTo(409);
		assertCreatedHttp(createdFirst, sequentialToken, sequentialCategory, "14.00", "Lunch");
		assertErrorEnvelope(conflict, 409, "Conflict", sequentialToken);

		Owner deletedFirstOwner = registerOwner();
		String deletedFirstToken = login(deletedFirstOwner.email());
		long deletedFirstCategory = createCategory(deletedFirstOwner, "FoodB", TransactionType.EXPENSE);
		HttpSnapshot deleted = deleteCategory(deletedFirstToken, deletedFirstCategory);
		HttpSnapshot missing = postTransaction(deletedFirstToken, deletedFirstCategory, "15.00", "Dinner");
		assertThat(deleted.status()).isEqualTo(204);
		assertThat(missing.status()).isEqualTo(404);
		assertErrorEnvelope(missing, 404, "Not Found", deletedFirstToken);

		Owner racedOwner = registerOwner();
		String token = login(racedOwner.email());
		long racedCategory = createCategory(racedOwner, "FoodC", TransactionType.EXPENSE);
		RacePair<HttpSnapshot, HttpSnapshot> race = race(
				() -> postTransaction(token, racedCategory, "16.00", "Snack"),
				() -> deleteCategory(token, racedCategory));
		assertThat(race.first().succeeded()).isTrue();
		assertThat(race.second().succeeded()).isTrue();
		HttpSnapshot post = race.first().value();
		HttpSnapshot deleteResult = race.second().value();
		if (post.status() == 201 && deleteResult.status() == 409) {
			assertCreatedHttp(post, token, racedCategory, "16.00", "Snack");
			assertErrorEnvelope(deleteResult, 409, "Conflict", token);
			assertThat(categoryExists(racedCategory)).isTrue();
			assertThat(referenceCount(racedCategory)).isEqualTo(1);
		}
		else {
			assertThat(post.status()).isEqualTo(404);
			assertThat(deleteResult.status()).isEqualTo(204);
			assertErrorEnvelope(post, 404, "Not Found", token);
			assertThat(categoryExists(racedCategory)).isFalse();
			assertThat(referenceCount(racedCategory)).isZero();
		}
		assertConsistentReferences(racedOwner.userId());
	}

	private void assertCreateVersusCategoryDelete(Owner owner, long categoryId,
			RacePair<TransactionResponse, Void> race) {
		if (race.first().succeeded()) {
			assertThat(race.second().error()).isInstanceOf(CategoryInUseException.class);
			assertThat(categoryExists(categoryId)).isTrue();
			assertThat(referenceCount(categoryId)).isEqualTo(1);
			assertThat(transactionCount(owner.userId())).isEqualTo(1);
			assertThat(transactionCategory(race.first().value().id())).isEqualTo(categoryId);
		}
		else {
			assertThat(race.second().succeeded()).isTrue();
			assertThat(race.first().error()).isInstanceOf(CategoryNotFoundException.class);
			assertThat(categoryExists(categoryId)).isFalse();
			assertThat(referenceCount(categoryId)).isZero();
			assertThat(transactionCount(owner.userId())).isZero();
		}
	}

	private void assertReassignmentVersusDestinationDeletion(Owner owner, boolean reassignFirst) {
		long source = createCategory(owner, reassignFirst ? "FoodA" : "FoodB", TransactionType.EXPENSE);
		long destination = createCategory(owner, reassignFirst ? "TravelA" : "TravelB", TransactionType.EXPENSE);
		TransactionResponse created = createExpense(owner, source, "21.00", "Taxi");
		if (reassignFirst) {
			succeed(() -> transactionService.updateTransaction(owner.email(), created.id(),
					request("21.00", TransactionType.EXPENSE, "Taxi", TX_DATE, destination)));
			CallResult<Void> blocked = fail(() -> categoryService.deleteCategory(owner.email(), destination));
			assertThat(blocked.error()).isInstanceOf(CategoryInUseException.class);
			assertThat(transactionCategory(created.id())).isEqualTo(destination);
			assertThat(transactionAmount(created.id())).isEqualByComparingTo("21.00");
		}
		else {
			succeed(() -> categoryService.deleteCategory(owner.email(), destination));
			CallResult<TransactionResponse> missing = fail(() -> transactionService.updateTransaction(owner.email(),
					created.id(), request("21.00", TransactionType.EXPENSE, "Taxi", TX_DATE, destination)));
			assertThat(missing.error()).isInstanceOf(CategoryNotFoundException.class);
			assertThat(transactionCategory(created.id())).isEqualTo(source);
			assertThat(transactionAmount(created.id())).isEqualByComparingTo("21.00");
		}
		assertThat(transactionCount(owner.userId())).isEqualTo(1);
		assertThat(transactionRow(created.id()).get("user_id")).isEqualTo(owner.userId());
	}

	private void assertReassignmentVersusDeleteOutcome(Owner owner, TransactionResponse created, long source,
			long destination, RacePair<TransactionResponse, Void> race) {
		assertThat(transactionCount(owner.userId())).isEqualTo(1);
		assertThat(transactionRow(created.id()).get("user_id")).isEqualTo(owner.userId());
		if (race.first().succeeded()) {
			assertThat(race.second().error()).isInstanceOf(CategoryInUseException.class);
			assertThat(transactionCategory(created.id())).isEqualTo(destination);
			assertThat(categoryExists(destination)).isTrue();
		}
		else {
			assertThat(race.second().succeeded()).isTrue();
			assertThat(race.first().error()).isInstanceOf(CategoryNotFoundException.class);
			assertThat(transactionCategory(created.id())).isEqualTo(source);
			assertThat(transactionAmount(created.id())).isEqualByComparingTo("21.00");
			assertThat(categoryExists(destination)).isFalse();
		}
	}

	private void assertReassignmentVersusDestinationTypeChange(Owner owner, boolean reassignFirst) {
		long source = createCategory(owner, reassignFirst ? "FoodA" : "FoodB", TransactionType.EXPENSE);
		long destination = createCategory(owner, reassignFirst ? "TravelA" : "TravelB", TransactionType.EXPENSE);
		TransactionResponse created = createExpense(owner, source, "22.00", "Bus");
		if (reassignFirst) {
			succeed(() -> transactionService.updateTransaction(owner.email(), created.id(),
					request("22.00", TransactionType.EXPENSE, "Bus", TX_DATE, destination)));
			CallResult<CategoryResponse> blocked = fail(() -> categoryService.updateCategory(owner.email(), destination,
					new CategoryUpdateRequest(reassignFirst ? "TravelA" : "TravelB", TransactionType.INCOME, null)));
			assertThat(blocked.error()).isInstanceOf(CategoryInUseException.class);
			assertThat(transactionCategory(created.id())).isEqualTo(destination);
			assertThat(transactionType(created.id())).isEqualTo("EXPENSE");
			assertThat(transactionAmount(created.id())).isEqualByComparingTo("22.00");
			assertThat(categoryType(destination)).isEqualTo("EXPENSE");
		}
		else {
			succeed(() -> categoryService.updateCategory(owner.email(), destination,
					new CategoryUpdateRequest("TravelB", TransactionType.INCOME, null)));
			CallResult<TransactionResponse> mismatch = fail(() -> transactionService.updateTransaction(owner.email(),
					created.id(), request("22.00", TransactionType.EXPENSE, "Bus", TX_DATE, destination)));
			assertThat(mismatch.error()).isInstanceOf(TransactionTypeMismatchException.class);
			assertThat(transactionCategory(created.id())).isEqualTo(source);
			assertThat(transactionType(created.id())).isEqualTo("EXPENSE");
			assertThat(transactionAmount(created.id())).isEqualByComparingTo("22.00");
			assertThat(categoryType(destination)).isEqualTo("INCOME");
		}
		assertThat(transactionCount(owner.userId())).isEqualTo(1);
		assertThat(transactionRow(created.id()).get("user_id")).isEqualTo(owner.userId());
		assertConsistentReferences(owner.userId());
	}

	private void assertTransactionBoundConnection() {
		Connection connection = DataSourceUtils.getConnection(dataSource);
		try {
			assertThat(DataSourceUtils.isConnectionTransactional(connection, dataSource)).isTrue();
		}
		finally {
			DataSourceUtils.releaseConnection(connection, dataSource);
		}
	}

	private static void clearRepositoryProbes() {
		OWNER_LOCK_OBSERVATION.remove();
		SAVE_AND_FLUSH_OBSERVATION.remove();
	}

	private void requireApprovedDatabase() throws SQLException {
		try (Connection connection = dataSource.getConnection()) {
			String product = connection.getMetaData().getDatabaseProductName();
			String url = connection.getMetaData().getURL();
			if (product == null || !product.toLowerCase(Locale.ROOT).contains("mysql")) {
				throw new IllegalStateException("Transaction MySQL concurrency tests refuse a non-MySQL connection");
			}
			if (!APPROVED_DATABASE.equals(connection.getCatalog())
					|| !MySqlTransactionIntegrationSafetyInitializer.APPROVED_URL.equals(url)) {
				throw new IllegalStateException(
						"Transaction MySQL concurrency tests refuse any database other than expense_tracker_transaction_it");
			}
		}
		String selected = jdbcTemplate.queryForObject("SELECT DATABASE()", String.class);
		if (!APPROVED_DATABASE.equals(selected)) {
			throw new IllegalStateException(
					"Transaction MySQL concurrency tests refuse any database other than expense_tracker_transaction_it");
		}
	}

	private Owner registerOwner() {
		String email = EMAIL_PREFIX + UUID.randomUUID() + "@example.com";
		UserResponse registered = authService.register(new RegisterRequest("Owner", email, PASSWORD));
		fixtures.add(new Fixture(email, registered.id()));
		return new Owner(email, registered.id());
	}

	private String login(String email) {
		return authService.login(new LoginRequest(email, PASSWORD)).accessToken();
	}

	private long createCategory(Owner owner, String name, TransactionType type) {
		return categoryService.createCategory(owner.email(), new CategoryCreateRequest(name, type, null)).id();
	}

	private TransactionResponse createExpense(Owner owner, long categoryId, String amount, String description) {
		return transactionService.createTransaction(owner.email(),
				request(amount, TransactionType.EXPENSE, description, TX_DATE, categoryId));
	}

	private static TransactionRequest request(String amount, TransactionType type, String description, LocalDate date,
			long categoryId) {
		return new TransactionRequest(new BigDecimal(amount), type, description, date, categoryId);
	}

	private HttpSnapshot postTransaction(String token, long categoryId, String amount, String description)
			throws Exception {
		String body = objectMapper.writeValueAsString(Map.of(
				"amount", new BigDecimal(amount),
				"type", "EXPENSE",
				"description", description,
				"transactionDate", TX_DATE.toString(),
				"categoryId", categoryId));
		MvcResult result = mockMvc.perform(post("/api/transactions")
				.contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.content(body))
				.andReturn();
		return new HttpSnapshot(result.getResponse().getStatus(), result.getResponse().getContentAsString(),
				result.getResponse().getHeader(HttpHeaders.LOCATION));
	}

	private HttpSnapshot deleteCategory(String token, long categoryId) throws Exception {
		MvcResult result = mockMvc.perform(delete("/api/categories/" + categoryId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andReturn();
		return new HttpSnapshot(result.getResponse().getStatus(), result.getResponse().getContentAsString(),
				result.getResponse().getHeader(HttpHeaders.LOCATION));
	}

	private void assertCreatedHttp(HttpSnapshot created, String token, long categoryId, String amount,
			String description) throws Exception {
		JsonNode json = objectMapper.readTree(created.body());
		long id = json.get("id").asLong();
		assertThat(created.location()).isEqualTo("/api/transactions/" + id);
		assertThat(json.get("amount").decimalValue()).isEqualByComparingTo(amount);
		assertThat(json.get("type").asString()).isEqualTo("EXPENSE");
		assertThat(json.get("description").asString()).isEqualTo(description);
		assertThat(json.get("categoryId").asLong()).isEqualTo(categoryId);
		assertNoSecrets(created.body(), token);
	}

	private void assertErrorEnvelope(HttpSnapshot snapshot, int status, String error, String token) throws Exception {
		JsonNode json = objectMapper.readTree(snapshot.body());
		assertThat(json.get("status").asInt()).isEqualTo(status);
		assertThat(json.get("error").asString()).isEqualTo(error);
		assertThat(json.get("message").asString()).isNotBlank();
		assertThat(json.get("path").asString()).isNotBlank();
		assertThat(json.get("timestamp").asString()).isNotBlank();
		assertThat(json.get("fieldErrors").isArray()).isTrue();
		assertNoSecrets(snapshot.body(), token);
	}

	private static void assertNoSecrets(String body, String token) {
		assertThat(body).doesNotContain(PASSWORD);
		assertThat(body).doesNotContain(token);
		assertThat(body).doesNotContain("SQL");
		assertThat(body).doesNotContain("Exception");
	}

	private <T> CallResult<T> succeed(Callable<T> action) {
		try {
			return new CallResult<>(action.call(), null);
		}
		catch (Exception exception) {
			throw new AssertionError("expected success", exception);
		}
	}

	private CallResult<Void> succeed(Runnable action) {
		return succeed(() -> {
			action.run();
			return null;
		});
	}

	private <T> CallResult<T> fail(Callable<T> action) {
		try {
			return new CallResult<>(action.call(), null);
		}
		catch (Exception exception) {
			return new CallResult<>(null, exception);
		}
	}

	private CallResult<Void> fail(Runnable action) {
		return fail(() -> {
			action.run();
			return null;
		});
	}

	private <A, B> RacePair<A, B> race(Callable<A> first, Callable<B> second) throws Exception {
		workersTerminated.set(false);
		CyclicBarrier start = new CyclicBarrier(2);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		Throwable failure = null;
		RacePair<A, B> result = null;
		try {
			Future<CallResult<A>> firstTask = executor.submit(() -> runOne(start, first));
			Future<CallResult<B>> secondTask = executor.submit(() -> runOne(start, second));
			result = new RacePair<>(get(firstTask), get(secondTask));
			rejectUnexpected(result.first());
			rejectUnexpected(result.second());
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
			restoreInterrupt(failure);
			rethrow(failure);
		}
		return result;
	}

	private <T> CallResult<T> runOne(CyclicBarrier start, Callable<T> action) {
		try {
			start.await(BARRIER_SECONDS, TimeUnit.SECONDS);
			return new CallResult<>(action.call(), null);
		}
		catch (Throwable exception) {
			if (exception instanceof InterruptedException) {
				Thread.currentThread().interrupt();
			}
			return new CallResult<>(null, exception);
		}
	}

	private static <T> T get(Future<T> future) throws Exception {
		try {
			return future.get(WORKER_SECONDS, TimeUnit.SECONDS);
		}
		catch (TimeoutException exception) {
			future.cancel(true);
			throw new IllegalStateException("worker did not complete before the timeout", exception);
		}
		catch (ExecutionException exception) {
			Throwable cause = exception.getCause() == null ? exception : exception.getCause();
			if (cause instanceof Exception checked) {
				throw checked;
			}
			throw new IllegalStateException("worker failed", cause);
		}
	}

	private static void rejectUnexpected(CallResult<?> result) {
		if (result.error() == null) {
			return;
		}
		Throwable error = result.error();
		if (error instanceof CategoryInUseException || error instanceof CategoryNotFoundException
				|| error instanceof TransactionNotFoundException || error instanceof TransactionTypeMismatchException) {
			return;
		}
		throw new IllegalStateException("unexpected worker exception", error);
	}

	private List<LockWait> awaitCorrelatedLock(long holderConnectionId, AtomicBoolean serviceFinished)
			throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(LOCK_OBSERVE_SECONDS);
		List<LockWait> waits = List.of();
		while (System.nanoTime() < deadline) {
			if (serviceFinished.get()) {
				throw new IllegalStateException("competing write completed before a correlated owner lock wait");
			}
			waits = correlatedWaits(holderConnectionId);
			if (!waits.isEmpty() && !serviceFinished.get()) {
				return waits;
			}
			Thread.sleep(LOCK_POLL_MILLIS);
		}
		throw new IllegalStateException("No correlated users row lock wait was observed for the holder connection");
	}

	private List<LockWait> correlatedWaits(long holderConnectionId) {
		return jdbcTemplate.query(LOCK_WAIT_SQL, (resultSet, row) -> new LockWait(
				resultSet.getLong(5),
				resultSet.getLong(6)), holderConnectionId);
	}

	private void terminate(ExecutorService executor) throws InterruptedException {
		try {
			executor.shutdown();
			if (!executor.awaitTermination(SHUTDOWN_SECONDS, TimeUnit.SECONDS)) {
				executor.shutdownNow();
				if (!executor.awaitTermination(SHUTDOWN_SECONDS, TimeUnit.SECONDS)) {
					workersTerminated.set(false);
					throw new IllegalStateException(
							"concurrency workers did not terminate; fixture cleanup requires investigation");
				}
			}
			workersTerminated.set(true);
		}
		catch (InterruptedException exception) {
			workersTerminated.set(false);
			executor.shutdownNow();
			Thread.currentThread().interrupt();
			throw exception;
		}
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

	private static void restoreInterrupt(Throwable failure) {
		if (failure instanceof InterruptedException) {
			Thread.currentThread().interrupt();
		}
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

	private boolean categoryExists(long id) {
		Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM categories WHERE id = ?", Integer.class, id);
		return count != null && count > 0;
	}

	private boolean transactionExists(long id) {
		Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM transactions WHERE id = ?", Integer.class, id);
		return count != null && count > 0;
	}

	private int referenceCount(long categoryId) {
		Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM transactions WHERE category_id = ?",
				Integer.class, categoryId);
		return count == null ? 0 : count;
	}

	private int transactionCount(long userId) {
		return countByUser("transactions", userId);
	}

	private int countByUser(String table, long userId) {
		String sql = switch (table) {
			case "categories" -> "SELECT COUNT(*) FROM categories WHERE user_id = ?";
			case "transactions" -> "SELECT COUNT(*) FROM transactions WHERE user_id = ?";
			default -> throw new IllegalArgumentException("Unsupported fixture count");
		};
		Integer count = jdbcTemplate.queryForObject(sql, Integer.class, userId);
		return count == null ? 0 : count;
	}

	private String categoryType(long id) {
		return jdbcTemplate.queryForObject("SELECT type FROM categories WHERE id = ?", String.class, id);
	}

	private String transactionType(long id) {
		return jdbcTemplate.queryForObject("SELECT type FROM transactions WHERE id = ?", String.class, id);
	}

	private long transactionCategory(long id) {
		return jdbcTemplate.queryForObject("SELECT category_id FROM transactions WHERE id = ?", Long.class, id);
	}

	private BigDecimal transactionAmount(long id) {
		return jdbcTemplate.query("SELECT amount FROM transactions WHERE id = ?", rs -> {
			assertThat(rs.next()).isTrue();
			return rs.getBigDecimal("amount");
		}, id);
	}

	private Map<String, Object> transactionRow(long id) {
		return jdbcTemplate.queryForMap("""
				SELECT id, amount, type, description, transaction_date, user_id, category_id, created_at, updated_at
				FROM transactions WHERE id = ?
				""", id);
	}

	private LocalDateTime transactionTimestamp(long id, String column) {
		Object value = transactionRow(id).get(column);
		if (value instanceof LocalDateTime localDateTime) {
			return localDateTime;
		}
		if (value instanceof Timestamp timestamp) {
			return timestamp.toLocalDateTime();
		}
		throw new IllegalArgumentException("Unsupported timestamp value");
	}

	private void assertPersistedTransaction(long id, long userId, long categoryId, String amount, String type,
			String description, LocalDate date) {
		Map<String, Object> row = transactionRow(id);
		assertThat(new BigDecimal(row.get("amount").toString())).isEqualByComparingTo(amount);
		assertThat(String.valueOf(row.get("type"))).isEqualTo(type);
		assertThat(row.get("description")).isEqualTo(description);
		assertThat(row.get("transaction_date").toString()).isEqualTo(date.toString());
		assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(userId);
		assertThat(((Number) row.get("category_id")).longValue()).isEqualTo(categoryId);
	}

	private void assertCompleteUpdate(TransactionResponse response, TransactionRequest request, long categoryId,
			String categoryName) {
		assertThat(response.amount()).isEqualByComparingTo(request.amount());
		assertThat(response.description()).isEqualTo(request.description());
		assertThat(response.transactionDate()).isEqualTo(request.transactionDate());
		assertThat(response.categoryId()).isEqualTo(categoryId);
		assertThat(response.categoryName()).isEqualTo(categoryName);
		assertThat(response.type()).isEqualTo(request.type());
	}

	private boolean matchesRequest(Map<String, Object> stored, TransactionRequest request, long categoryId) {
		return new BigDecimal(stored.get("amount").toString()).compareTo(request.amount()) == 0
				&& request.description().equals(stored.get("description"))
				&& request.transactionDate().toString().equals(stored.get("transaction_date").toString())
				&& ((Number) stored.get("category_id")).longValue() == categoryId
				&& request.type().name().equals(String.valueOf(stored.get("type")));
	}

	private void assertUnchanged(long id, Map<String, Object> original) {
		Map<String, Object> current = transactionRow(id);
		assertThat(((Number) current.get("id")).longValue()).isEqualTo(((Number) original.get("id")).longValue());
		assertThat(((Number) current.get("user_id")).longValue())
				.isEqualTo(((Number) original.get("user_id")).longValue());
		assertThat(((Number) current.get("category_id")).longValue())
				.isEqualTo(((Number) original.get("category_id")).longValue());
		assertThat(new BigDecimal(current.get("amount").toString()))
				.isEqualByComparingTo(new BigDecimal(original.get("amount").toString()));
		assertThat(String.valueOf(current.get("type"))).isEqualTo(String.valueOf(original.get("type")));
		assertThat(current.get("description")).isEqualTo(original.get("description"));
		assertThat(current.get("transaction_date").toString()).isEqualTo(original.get("transaction_date").toString());
		assertThat(current.get("created_at").toString()).isEqualTo(original.get("created_at").toString());
		assertThat(current.get("updated_at").toString()).isEqualTo(original.get("updated_at").toString());
	}

	private void assertConsistentReferences(long userId) {
		Integer inconsistent = jdbcTemplate.queryForObject("""
				SELECT COUNT(*)
				FROM transactions t
				LEFT JOIN categories c ON c.id = t.category_id
				WHERE t.user_id = ?
					AND (c.id IS NULL OR c.user_id <> t.user_id OR c.type <> t.type)
				""", Integer.class, userId);
		assertThat(inconsistent).isZero();
	}

	private record Fixture(String email, Long userId) {
	}

	private record Owner(String email, Long userId) {
	}

	private record CallResult<T>(T value, Throwable error) {
		boolean succeeded() {
			return error == null;
		}
	}

	private record RacePair<A, B>(CallResult<A> first, CallResult<B> second) {
	}

	private record HttpSnapshot(int status, String body, String location) {
	}

	private record LockWait(long blockingConnectionId, long requestingConnectionId) {
	}

	@FunctionalInterface
	private interface OwnerLockObservation {
		void afterOwnerLock();
	}

	@FunctionalInterface
	private interface SaveAndFlushObservation {
		void afterSaveAndFlush();
	}

	private interface ProbeRepository {
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class RepositoryProbeConfiguration {

		@Bean
		static BeanPostProcessor transactionConcurrencyRepositoryProbe() {
			return new BeanPostProcessor() {
				@Override
				public Object postProcessAfterInitialization(Object bean, String beanName) {
					if (!(bean instanceof UserRepository) && !(bean instanceof TransactionRepository)) {
						return bean;
					}
					if (bean instanceof ProbeRepository) {
						return bean;
					}
					ProxyFactory factory = new ProxyFactory(bean);
					factory.setProxyTargetClass(false);
					factory.setInterfaces(ClassUtils.getAllInterfaces(bean));
					factory.addInterface(ProbeRepository.class);
					factory.addAdvice(REPOSITORY_PROBE_INTERCEPTOR);
					return factory.getProxy();
				}
			};
		}
	}

	private static final class DelegatingRepositoryInterceptor implements MethodInterceptor {

		@Override
		public Object invoke(MethodInvocation invocation) throws Throwable {
			Object result = invocation.proceed();
			Method method = invocation.getMethod();
			if (method.getDeclaringClass() == Object.class) {
				return result;
			}
			OwnerLockObservation ownerLockObservation = OWNER_LOCK_OBSERVATION.get();
			if (ownerLockObservation != null && "findByEmailForUpdate".equals(method.getName())) {
				ownerLockObservation.afterOwnerLock();
			}
			SaveAndFlushObservation saveAndFlushObservation = SAVE_AND_FLUSH_OBSERVATION.get();
			if (saveAndFlushObservation != null && "saveAndFlush".equals(method.getName())
					&& invocation.getArguments().length == 1
					&& invocation.getArguments()[0] instanceof Transaction) {
				saveAndFlushObservation.afterSaveAndFlush();
			}
			return result;
		}
	}

}
