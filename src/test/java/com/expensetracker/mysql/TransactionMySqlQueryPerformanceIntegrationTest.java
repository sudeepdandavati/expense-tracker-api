package com.expensetracker.mysql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.dto.response.TransactionPageResponse;
import com.expensetracker.dto.response.TransactionResponse;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.exception.TransactionNotFoundException;
import com.expensetracker.service.TransactionService;

import jakarta.persistence.EntityManagerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("mysql-transaction-it")
@ContextConfiguration(initializers = MySqlTransactionIntegrationSafetyInitializer.class)
@Import(TransactionMySqlQueryPerformanceIntegrationTest.SqlCaptureConfiguration.class)
@EnabledIfEnvironmentVariable(named = "MYSQL_TRANSACTION_IT", matches = "true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
@Timeout(180)
class TransactionMySqlQueryPerformanceIntegrationTest {

	private static final String APPROVED_DATABASE = "expense_tracker_transaction_it";

	private static final String EMAIL_PREFIX = "phase5-mysql-qp-";

	private static final String PASSWORD = "Password1!";

	private static final LocalDate DATE_START = LocalDate.of(2026, 1, 1);

	private static final LocalDateTime TIMESTAMP_START = LocalDateTime.of(2026, 1, 1, 0, 0);

	private static final int DATE_SPAN_DAYS = 180;

	private static final int CATEGORIES_PER_USER = 10;

	private static final int OWNER_A_TRANSACTIONS = 6000;

	private static final int OWNER_B_TRANSACTIONS = 3000;

	private static final int OWNER_C_TRANSACTIONS = 1000;

	private static final int TOTAL_TRANSACTIONS = 10000;

	private static final int BATCH_SIZE = 500;

	private static final int QUERY_COUNT_BOUND = 4;

	private static final int JDBC_QUERY_TIMEOUT_SECONDS = 30;

	private static final int EXPLAIN_TIMEOUT_SECONDS = 30;

	private static final Path REPORT_PATH = Path.of("target", "transaction-query-performance-report.txt");

	private static final Object REPORT_LOCK = new Object();

	private static final ThreadLocal<CaptureSession> CAPTURE_SESSION = new ThreadLocal<>();

	private static final Set<String> SUPPORTED_SETTERS = Set.of(
			"setNull", "setBoolean", "setByte", "setShort", "setInt", "setLong", "setFloat", "setDouble",
			"setBigDecimal", "setString", "setBytes", "setDate", "setTime", "setTimestamp", "setObject",
			"setNString");

	private static final Set<String> UNSUPPORTED_SETTERS = Set.of(
			"setAsciiStream", "setUnicodeStream", "setBinaryStream", "setCharacterStream", "setNCharacterStream",
			"setBlob", "setClob", "setNClob", "setArray", "setRef", "setURL", "setRowId", "setSQLXML");

	@Autowired
	private DataSource dataSource;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private TransactionService transactionService;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	@Autowired
	private ObjectMapper objectMapper;

	private JdbcTemplate fixtureJdbc;

	private TransactionTemplate transactionTemplate;

	private final Map<Long, String> fixtureUsers = new LinkedHashMap<>();

	private Owner ownerA;

	private Owner ownerB;

	private Owner ownerC;

	private List<FixtureRow> fixtureRows = List.of();

	@BeforeAll
	@Timeout(90)
	void createFixture() throws Exception {
		fixtureJdbc = new JdbcTemplate(dataSource);
		fixtureJdbc.setQueryTimeout(JDBC_QUERY_TIMEOUT_SECONDS);
		transactionTemplate = new TransactionTemplate(transactionManager);
		transactionTemplate.setTimeout(60);
		resetReport();
		requireApprovedDatabase();
		requireEmptyIntegrationDatabase();
		try {
			String passwordHash = passwordEncoder.encode(PASSWORD);
			transactionTemplate.executeWithoutResult(status -> insertFixture(passwordHash));
			loadFixtureRows();
			assertFixtureCounts();
			assertFixtureWorkloads();
			diagnose("FIXTURE", "Committed diagnostic fixture created",
					"users=3 categories=30 transactions=" + TOTAL_TRANSACTIONS);
		}
		catch (Throwable failure) {
			try {
				cleanupTrackedFixture();
			}
			catch (Throwable cleanupFailure) {
				failure.addSuppressed(cleanupFailure);
			}
			throw failure;
		}
	}

	@AfterAll
	@Timeout(60)
	void cleanupFixture() throws Exception {
		cleanupTrackedFixture();
	}

	@BeforeEach
	@Timeout(30)
	void verifyDatabaseIdentity() throws SQLException {
		requireApprovedDatabase();
	}

	@AfterEach
	void clearCaptureSession() {
		CaptureSession leftover = CAPTURE_SESSION.get();
		CAPTURE_SESSION.remove();
		assertThat(leftover).as("SQL capture session must not leak across tests").isNull();
	}

	@Test
	void qp01_actualIndexInventory() throws Exception {
		List<Map<String, Object>> transactionIndexes = indexRows("transactions");
		assertIndexColumns(transactionIndexes, "PRIMARY", List.of("id"));
		assertIndexColumns(transactionIndexes, "idx_transactions_user_id", List.of("user_id"));
		assertIndexColumns(transactionIndexes, "idx_transactions_category_id", List.of("category_id"));
		assertIndexColumns(transactionIndexes, "idx_transactions_user_id_transaction_date",
				List.of("user_id", "transaction_date"));
		assertIndexColumns(transactionIndexes, "idx_transactions_user_id_type", List.of("user_id", "type"));

		List<Map<String, Object>> userIndexes = indexRows("users");
		List<Map<String, Object>> categoryIndexes = indexRows("categories");
		assertThat(indexColumns(userIndexes, "PRIMARY")).containsExactly("id");
		assertThat(indexColumns(categoryIndexes, "PRIMARY")).containsExactly("id");
		diagnose("QP01", "Transaction indexes", formatIndexes(transactionIndexes));
		diagnose("QP01", "User indexes", formatIndexes(userIndexes));
		diagnose("QP01", "Category indexes", formatIndexes(categoryIndexes));
	}

	@Test
	void qp02_ownerScopedTransactionLookup() throws Exception {
		FixtureRow owned = rowsFor(ownerA).get(0);
		CapturedWork<TransactionResponse> captured = capture(() -> transactionService.getTransaction(ownerA.email(),
				owned.id()));
		assertThat(captured.value().id()).isEqualTo(owned.id());
		assertThat(captured.value().categoryName()).isEqualTo(owned.categoryName());
		assertThatThrownBy(() -> transactionService.getTransaction(ownerB.email(), owned.id()))
				.isInstanceOf(TransactionNotFoundException.class)
				.hasMessage("Transaction not found");
		analyzeLookupCapture("QP02", captured.statements());
	}

	@Test
	void qp03_defaultPaginatedListing() throws Exception {
		CapturedWork<TransactionPageResponse> captured = capture(
				() -> transactionService.getTransactions(ownerA.email(), TransactionFilter.defaults()));
		TransactionPageResponse page = captured.value();
		List<FixtureRow> expected = sorted(rowsFor(ownerA), defaultOrder());
		assertPage(page, expected, 0, 20, OWNER_A_TRANSACTIONS);
		assertOwnerScope(page, ownerA);
		analyzeListCapture("QP03", captured.statements(), false);
	}

	@Test
	void qp04_transactionTypeFiltering() throws Exception {
		CapturedWork<TransactionPageResponse> income = capture(() -> transactionService.getTransactions(ownerA.email(),
				filter(0, 20, TransactionType.INCOME, null, null, null, null, null)));
		CapturedWork<TransactionPageResponse> expense = capture(() -> transactionService.getTransactions(ownerA.email(),
				filter(0, 20, TransactionType.EXPENSE, null, null, null, null, null)));
		List<FixtureRow> expectedIncome = sorted(filterRows(rowsFor(ownerA), TransactionType.INCOME, null, null, null),
				defaultOrder());
		List<FixtureRow> expectedExpense = sorted(filterRows(rowsFor(ownerA), TransactionType.EXPENSE, null, null, null),
				defaultOrder());
		assertPage(income.value(), expectedIncome, 0, 20, expectedIncome.size());
		assertPage(expense.value(), expectedExpense, 0, 20, expectedExpense.size());
		assertThat(income.value().content()).allMatch(item -> item.type() == TransactionType.INCOME);
		assertThat(expense.value().content()).allMatch(item -> item.type() == TransactionType.EXPENSE);
		analyzeListCapture("QP04-INCOME", income.statements(), false);
		analyzeListCapture("QP04-EXPENSE", expense.statements(), false);
		diagnose("QP04", "Index observation",
				"user_id/type index consideration is recorded from EXPLAIN possible_keys/key; a different valid plan is not a failure");
	}

	@Test
	void qp05_categoryFiltering() throws Exception {
		CategoryRef ownedCategory = ownerA.categories().get(0);
		CategoryRef foreignCategory = ownerB.categories().get(0);
		CapturedWork<TransactionPageResponse> owned = capture(() -> transactionService.getTransactions(ownerA.email(),
				filter(0, 20, null, ownedCategory.id(), null, null, null, null)));
		CapturedWork<TransactionPageResponse> foreign = capture(() -> transactionService.getTransactions(ownerA.email(),
				filter(0, 20, null, foreignCategory.id(), null, null, null, null)));
		List<FixtureRow> expected = sorted(filterRows(rowsFor(ownerA), null, ownedCategory.id(), null, null),
				defaultOrder());
		assertPage(owned.value(), expected, 0, 20, expected.size());
		assertThat(owned.value().content()).allMatch(item -> item.categoryId().equals(ownedCategory.id()));
		assertThat(foreign.value().content()).isEmpty();
		assertThat(foreign.value().totalElements()).isZero();
		analyzeListCapture("QP05-OWNED", owned.statements(), false);
		analyzeListCapture("QP05-FOREIGN", foreign.statements(), false);
	}

	@Test
	void qp06_startDateFiltering() throws Exception {
		LocalDate start = DATE_START.plusDays(30);
		CapturedWork<TransactionPageResponse> captured = capture(() -> transactionService.getTransactions(ownerA.email(),
				filter(0, 20, null, null, start, null, null, null)));
		List<FixtureRow> expected = sorted(filterRows(rowsFor(ownerA), null, null, start, null), defaultOrder());
		assertPage(captured.value(), expected, 0, 20, expected.size());
		assertThat(captured.value().content()).allMatch(item -> !item.transactionDate().isBefore(start));
		assertThat(rowsFor(ownerA).stream().anyMatch(row -> row.transactionDate().equals(start))).isTrue();
		analyzeListCapture("QP06", captured.statements(), false);
	}

	@Test
	void qp07_endDateFiltering() throws Exception {
		LocalDate end = DATE_START.plusDays(45);
		CapturedWork<TransactionPageResponse> captured = capture(() -> transactionService.getTransactions(ownerA.email(),
				filter(0, 20, null, null, null, end, null, null)));
		List<FixtureRow> expected = sorted(filterRows(rowsFor(ownerA), null, null, null, end), defaultOrder());
		assertPage(captured.value(), expected, 0, 20, expected.size());
		assertThat(captured.value().content()).allMatch(item -> !item.transactionDate().isAfter(end));
		assertThat(rowsFor(ownerA).stream().anyMatch(row -> row.transactionDate().equals(end))).isTrue();
		analyzeListCapture("QP07", captured.statements(), false);
	}

	@Test
	void qp08_dateRangeFiltering() throws Exception {
		LocalDate start = DATE_START.plusDays(10);
		LocalDate end = DATE_START.plusDays(40);
		CapturedWork<TransactionPageResponse> captured = capture(() -> transactionService.getTransactions(ownerA.email(),
				filter(0, 20, null, null, start, end, null, null)));
		List<FixtureRow> expected = sorted(filterRows(rowsFor(ownerA), null, null, start, end), defaultOrder());
		assertPage(captured.value(), expected, 0, 20, expected.size());
		assertThat(captured.value().content())
				.allMatch(item -> !item.transactionDate().isBefore(start) && !item.transactionDate().isAfter(end));
		analyzeListCapture("QP08", captured.statements(), false);
		diagnose("QP08", "Index observation",
				"user_id/transaction_date index consideration is recorded from EXPLAIN; filesort or alternate keys are diagnostic only");
	}

	@Test
	void qp09_combinedFilters() throws Exception {
		CategoryRef category = ownerA.categories().get(2);
		LocalDate start = DATE_START.plusDays(5);
		LocalDate end = DATE_START.plusDays(80);
		CapturedWork<TransactionPageResponse> captured = capture(() -> transactionService.getTransactions(ownerA.email(),
				filter(0, 20, category.type(), category.id(), start, end, null, null)));
		List<FixtureRow> expected = sorted(
				filterRows(rowsFor(ownerA), category.type(), category.id(), start, end), defaultOrder());
		assertThat(expected).hasSizeGreaterThanOrEqualTo(20);
		assertPage(captured.value(), expected, 0, 20, expected.size());
		assertThat(captured.value().content()).allMatch(item -> item.type() == category.type()
				&& item.categoryId().equals(category.id())
				&& !item.transactionDate().isBefore(start)
				&& !item.transactionDate().isAfter(end));
		analyzeListCapture("QP09", captured.statements(), false);
	}

	@Test
	void qp10_amountSorting() throws Exception {
		CapturedWork<TransactionPageResponse> ascending = capture(() -> transactionService.getTransactions(ownerA.email(),
				filter(0, 20, null, null, null, null, "amount", "ASC")));
		CapturedWork<TransactionPageResponse> descending = capture(() -> transactionService
				.getTransactions(ownerA.email(), filter(0, 20, null, null, null, null, "amount", "DESC")));
		assertPage(ascending.value(), sorted(rowsFor(ownerA), amountOrder(true)), 0, 20, OWNER_A_TRANSACTIONS);
		assertPage(descending.value(), sorted(rowsFor(ownerA), amountOrder(false)), 0, 20, OWNER_A_TRANSACTIONS);
		assertTiedAmountOrder(ascending.value().content(), true);
		assertTiedAmountOrder(descending.value().content(), false);
		analyzeListCapture("QP10-ASC", ascending.statements(), false);
		analyzeListCapture("QP10-DESC", descending.statements(), false);
	}

	@Test
	void qp11_createdAtSorting() throws Exception {
		CapturedWork<TransactionPageResponse> ascending = capture(() -> transactionService.getTransactions(ownerA.email(),
				filter(0, 20, null, null, null, null, "createdAt", "ASC")));
		CapturedWork<TransactionPageResponse> descending = capture(() -> transactionService
				.getTransactions(ownerA.email(), filter(0, 20, null, null, null, null, "createdAt", "DESC")));
		assertPage(ascending.value(), sorted(rowsFor(ownerA), createdAtOrder(true)), 0, 20, OWNER_A_TRANSACTIONS);
		assertPage(descending.value(), sorted(rowsFor(ownerA), createdAtOrder(false)), 0, 20, OWNER_A_TRANSACTIONS);
		analyzeListCapture("QP11-ASC", ascending.statements(), false);
		analyzeListCapture("QP11-DESC", descending.statements(), false);
		diagnose("QP11", "Sort allowlist", "updatedAt sorting is not requested or supported");
	}

	@Test
	void qp12_directIdSorting() throws Exception {
		CapturedWork<TransactionPageResponse> ascending = capture(() -> transactionService.getTransactions(ownerA.email(),
				filter(0, 20, null, null, null, null, "id", "ASC")));
		CapturedWork<TransactionPageResponse> descending = capture(() -> transactionService
				.getTransactions(ownerA.email(), filter(0, 20, null, null, null, null, "id", "DESC")));
		assertPage(ascending.value(), sorted(rowsFor(ownerA), Comparator.comparingLong(FixtureRow::id)), 0, 20,
				OWNER_A_TRANSACTIONS);
		assertPage(descending.value(),
				sorted(rowsFor(ownerA), Comparator.comparingLong(FixtureRow::id).reversed()), 0, 20,
				OWNER_A_TRANSACTIONS);
		analyzeListCapture("QP12-ASC", ascending.statements(), false);
		analyzeListCapture("QP12-DESC", descending.statements(), false);
		diagnose("QP12", "Captured ORDER BY", summarizeOrderBy(ascending.statements()) + " | "
				+ summarizeOrderBy(descending.statements()));
	}

	@Test
	void qp13_paginationCountQueryDiagnostics() throws Exception {
		CapturedWork<TransactionPageResponse> captured = capture(() -> transactionService.getTransactions(ownerA.email(),
				filter(1, 20, null, null, null, null, null, null)));
		List<FixtureRow> expected = sorted(rowsFor(ownerA), defaultOrder());
		assertPage(captured.value(), expected, 1, 20, OWNER_A_TRANSACTIONS);
		assertThat(captured.value().content()).hasSize(20);
		analyzeListCapture("QP13", captured.statements(), true);
	}

	@Test
	void qp14_categoryFetchingAndNPlusOnePrevention() throws Exception {
		SessionFactory sessionFactory = entityManagerFactory.unwrap(SessionFactory.class);
		Statistics statistics = sessionFactory.getStatistics();
		boolean previouslyEnabled = statistics.isStatisticsEnabled();
		statistics.setStatisticsEnabled(true);
		try {
			statistics.clear();
			TransactionPageResponse small = transactionService.getTransactions(ownerA.email(),
					filter(0, 5, null, null, null, null, null, null));
			long smallCount = statistics.getPrepareStatementCount();
			statistics.clear();
			TransactionPageResponse large = transactionService.getTransactions(ownerA.email(),
					filter(0, 20, null, null, null, null, null, null));
			long largeCount = statistics.getPrepareStatementCount();
			assertThat(small.content()).hasSize(5);
			assertThat(large.content()).hasSize(20);
			assertThat(small.content()).allMatch(item -> item.categoryName() != null && !item.categoryName().isBlank());
			assertThat(large.content()).allMatch(item -> item.categoryName() != null && !item.categoryName().isBlank());
			assertThat(small.content().stream().map(TransactionResponse::categoryName).distinct().count())
					.isGreaterThan(1);
			assertThat(large.content().stream().map(TransactionResponse::categoryName).distinct().count())
					.isGreaterThan(1);
			assertThat(smallCount).isGreaterThan(0);
			assertThat(largeCount).isGreaterThan(0);
			assertThat(smallCount).isLessThanOrEqualTo(QUERY_COUNT_BOUND);
			assertThat(largeCount).isLessThanOrEqualTo(QUERY_COUNT_BOUND);
			assertThat(largeCount).isLessThanOrEqualTo(smallCount + 1);
			diagnose("QP14", "Prepare statement counts",
					"pageSize5=" + smallCount + " pageSize20=" + largeCount
							+ " bound=" + QUERY_COUNT_BOUND
							+ " expected architecture: owner lookup, content query, optional count query");
		}
		finally {
			statistics.setStatisticsEnabled(previouslyEnabled);
		}
	}

	@Test
	void qp15_largeOffsetPagination() throws Exception {
		CapturedWork<TimedPage> shallow = captureTimed(0);
		CapturedWork<TimedPage> deep = captureTimed(200);
		List<FixtureRow> expected = sorted(rowsFor(ownerA), defaultOrder());
		assertPage(shallow.value().page(), expected, 0, 20, OWNER_A_TRANSACTIONS);
		assertPage(deep.value().page(), expected, 200, 20, OWNER_A_TRANSACTIONS);
		analyzeListCapture("QP15-SHALLOW", shallow.statements(), false);
		analyzeListCapture("QP15-DEEP", deep.statements(), false);
		diagnose("QP15", "Observed timings ms",
				"shallow=" + shallow.value().elapsedMillis() + " deep=" + deep.value().elapsedMillis()
						+ " limitation=offset pagination still walks skipped rows; keyset pagination is not introduced");
	}

	private void insertFixture(String passwordHash) {
		ownerA = insertOwner("OwnerA", passwordHash, OWNER_A_TRANSACTIONS);
		ownerB = insertOwner("OwnerB", passwordHash, OWNER_B_TRANSACTIONS);
		ownerC = insertOwner("OwnerC", passwordHash, OWNER_C_TRANSACTIONS);
	}

	private Owner insertOwner(String name, String passwordHash, int transactionCount) {
		String email = EMAIL_PREFIX + name.toLowerCase(Locale.ROOT) + "-" + UUID.randomUUID() + "@example.com";
		fixtureJdbc.update("""
				INSERT INTO users (name, email, password, role, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?)
				""", name, email, passwordHash, "USER", Timestamp.valueOf(TIMESTAMP_START),
				Timestamp.valueOf(TIMESTAMP_START));
		Long userId = fixtureJdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
		fixtureUsers.put(userId, email);
		List<CategoryRef> categories = new ArrayList<>();
		for (int index = 0; index < CATEGORIES_PER_USER; index++) {
			TransactionType type = index < 5 ? TransactionType.EXPENSE : TransactionType.INCOME;
			String categoryName = (type == TransactionType.EXPENSE ? "Exp-" : "Inc-") + index;
			fixtureJdbc.update("""
					INSERT INTO categories (name, type, description, user_id, created_at, updated_at)
					VALUES (?, ?, ?, ?, ?, ?)
					""", categoryName, type.name(), "QP fixture", userId, Timestamp.valueOf(TIMESTAMP_START),
					Timestamp.valueOf(TIMESTAMP_START));
			Long categoryId = fixtureJdbc.queryForObject(
					"SELECT id FROM categories WHERE user_id = ? AND name = ? AND type = ?", Long.class, userId,
					categoryName, type.name());
			categories.add(new CategoryRef(categoryId, categoryName, type));
		}
		List<Object[]> batch = new ArrayList<>();
		for (int index = 0; index < transactionCount; index++) {
			int categoryIndex = categoryIndex(index);
			CategoryRef category = categories.get(categoryIndex);
			BigDecimal amount = amountFor(index);
			LocalDate date = dateFor(index);
			LocalDateTime createdAt = createdAtFor(index);
			batch.add(new Object[] { amount, category.type().name(), "QP-" + name + "-" + index, Date.valueOf(date),
					userId, category.id(), Timestamp.valueOf(createdAt), Timestamp.valueOf(createdAt) });
			if (batch.size() == BATCH_SIZE) {
				insertTransactionBatch(batch);
				batch.clear();
			}
		}
		if (!batch.isEmpty()) {
			insertTransactionBatch(batch);
		}
		return new Owner(email, userId, List.copyOf(categories), transactionCount);
	}

	private static int categoryIndex(int index) {
		return index % CATEGORIES_PER_USER;
	}

	private static LocalDate dateFor(int index) {
		return DATE_START.plusDays((index / CATEGORIES_PER_USER) % DATE_SPAN_DAYS);
	}

	private static BigDecimal amountFor(int index) {
		return BigDecimal.valueOf(1000L + (index % 40), 2);
	}

	private static LocalDateTime createdAtFor(int index) {
		return TIMESTAMP_START.plusMinutes(index / 3);
	}

	private void insertTransactionBatch(List<Object[]> batch) {
		fixtureJdbc.batchUpdate("""
				INSERT INTO transactions
					(amount, type, description, transaction_date, user_id, category_id, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?)
				""", batch);
	}

	private void loadFixtureRows() {
		fixtureRows = fixtureJdbc.query("""
				SELECT t.id, t.user_id, t.category_id, c.name AS category_name, t.amount, t.type, t.description,
					t.transaction_date, t.created_at, t.updated_at
				FROM transactions t
				INNER JOIN categories c ON c.id = t.category_id
				WHERE t.user_id IN (?, ?, ?)
				ORDER BY t.id
				""", (resultSet, row) -> new FixtureRow(
				resultSet.getLong("id"),
				resultSet.getLong("user_id"),
				resultSet.getLong("category_id"),
				resultSet.getString("category_name"),
				resultSet.getBigDecimal("amount"),
				TransactionType.valueOf(resultSet.getString("type")),
				resultSet.getString("description"),
				resultSet.getDate("transaction_date").toLocalDate(),
				resultSet.getTimestamp("created_at").toLocalDateTime(),
				resultSet.getTimestamp("updated_at").toLocalDateTime()),
				ownerA.userId(), ownerB.userId(), ownerC.userId());
	}

	private void assertFixtureCounts() {
		assertThat(countByUser("transactions", ownerA.userId())).isEqualTo(OWNER_A_TRANSACTIONS);
		assertThat(countByUser("transactions", ownerB.userId())).isEqualTo(OWNER_B_TRANSACTIONS);
		assertThat(countByUser("transactions", ownerC.userId())).isEqualTo(OWNER_C_TRANSACTIONS);
		assertThat(countByUser("categories", ownerA.userId())).isEqualTo(CATEGORIES_PER_USER);
		assertThat(countByUser("categories", ownerB.userId())).isEqualTo(CATEGORIES_PER_USER);
		assertThat(countByUser("categories", ownerC.userId())).isEqualTo(CATEGORIES_PER_USER);
		assertThat(fixtureRows).hasSize(TOTAL_TRANSACTIONS);
		assertThat(fixtureRows).allMatch(row -> row.type() == categoryType(row));
	}

	private void assertFixtureWorkloads() {
		List<FixtureRow> ownerARows = rowsFor(ownerA);
		List<FixtureRow> defaultOrdered = sorted(ownerARows, defaultOrder());
		assertThat(distinctCategories(defaultOrdered.subList(0, 5))).isGreaterThanOrEqualTo(2);
		assertThat(distinctCategories(defaultOrdered.subList(0, 20))).isGreaterThan(1);
		assertThat(ownerARows.stream().map(FixtureRow::type).distinct().count()).isEqualTo(2);
		assertThat(ownerARows.stream().map(FixtureRow::amount).distinct().count()).isLessThan(ownerARows.size());
		assertThat(ownerARows.stream().anyMatch(row -> ownerARows.stream()
				.filter(other -> other.amount().compareTo(row.amount()) == 0)
				.count() > 1)).isTrue();
		assertThat(ownerARows.stream().anyMatch(row -> ownerARows.stream()
				.filter(other -> other.createdAt().equals(row.createdAt()))
				.count() > 1)).isTrue();
		assertThat(ownerARows.stream().anyMatch(row -> row.transactionDate().equals(DATE_START.plusDays(5)))).isTrue();
		assertThat(ownerARows.stream().anyMatch(row -> row.transactionDate().equals(DATE_START.plusDays(10)))).isTrue();
		assertThat(ownerARows.stream().anyMatch(row -> row.transactionDate().equals(DATE_START.plusDays(30)))).isTrue();
		assertThat(ownerARows.stream().anyMatch(row -> row.transactionDate().equals(DATE_START.plusDays(40)))).isTrue();
		assertThat(ownerARows.stream().anyMatch(row -> row.transactionDate().equals(DATE_START.plusDays(45)))).isTrue();
		assertThat(ownerARows.stream().anyMatch(row -> row.transactionDate().equals(DATE_START.plusDays(80)))).isTrue();
		CategoryRef combinedCategory = ownerA.categories().get(2);
		List<FixtureRow> combined = filterRows(ownerARows, combinedCategory.type(), combinedCategory.id(),
				DATE_START.plusDays(5), DATE_START.plusDays(80));
		assertThat(combined).isNotEmpty();
		assertThat(combined.size()).isGreaterThanOrEqualTo(20);
		LocalDate latestDate = defaultOrdered.get(0).transactionDate();
		assertThat(distinctCategories(defaultOrdered.stream()
				.filter(row -> row.transactionDate().equals(latestDate))
				.toList())).isGreaterThan(1);
	}

	private static long distinctCategories(List<FixtureRow> rows) {
		return rows.stream().map(FixtureRow::categoryId).distinct().count();
	}

	private TransactionType categoryType(FixtureRow row) {
		return fixtureOwners().stream()
				.flatMap(owner -> owner.categories().stream())
				.filter(category -> category.id() == row.categoryId())
				.map(CategoryRef::type)
				.findFirst()
				.orElseThrow();
	}

	private List<Owner> fixtureOwners() {
		return List.of(ownerA, ownerB, ownerC);
	}

	private synchronized void cleanupTrackedFixture() throws Exception {
		if (fixtureUsers.isEmpty()) {
			return;
		}
		requireApprovedDatabase();
		Map<Long, String> pending = new LinkedHashMap<>(fixtureUsers);
		for (Map.Entry<Long, String> entry : pending.entrySet()) {
			verifyFixtureOwnership(entry.getKey(), entry.getValue());
		}
		if (transactionTemplate == null) {
			transactionTemplate = new TransactionTemplate(transactionManager);
			transactionTemplate.setTimeout(60);
		}
		transactionTemplate.executeWithoutResult(status -> {
			for (Long userId : pending.keySet()) {
				fixtureJdbc.update("DELETE FROM transactions WHERE user_id = ?", userId);
			}
			for (Long userId : pending.keySet()) {
				fixtureJdbc.update("DELETE FROM categories WHERE user_id = ?", userId);
				fixtureJdbc.update("DELETE FROM users WHERE id = ?", userId);
			}
		});
		for (Long userId : pending.keySet()) {
			assertThat(countByUser("transactions", userId)).isZero();
			assertThat(countByUser("categories", userId)).isZero();
			assertThat(fixtureJdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = ?", Integer.class, userId))
					.isZero();
		}
		fixtureUsers.clear();
		ownerA = null;
		ownerB = null;
		ownerC = null;
		fixtureRows = List.of();
	}

	private void verifyFixtureOwnership(long userId, String expectedEmail) {
		List<String> emails = fixtureJdbc.query("SELECT email FROM users WHERE id = ?",
				(resultSet, row) -> resultSet.getString("email"), userId);
		if (emails.isEmpty()) {
			return;
		}
		String actualEmail = emails.get(0);
		if (actualEmail == null || !actualEmail.equals(expectedEmail) || !actualEmail.startsWith(EMAIL_PREFIX)) {
			throw new IllegalStateException(
					"Transaction query-performance cleanup refused a user id that is not owned by this fixture");
		}
	}

	private void requireApprovedDatabase() throws SQLException {
		try (Connection connection = dataSource.getConnection()) {
			String product = connection.getMetaData().getDatabaseProductName();
			String url = connection.getMetaData().getURL();
			if (product == null || !product.toLowerCase(Locale.ROOT).contains("mysql")) {
				throw new IllegalStateException("Transaction query-performance tests refuse a non-MySQL connection");
			}
			if (!APPROVED_DATABASE.equals(connection.getCatalog())
					|| !MySqlTransactionIntegrationSafetyInitializer.APPROVED_URL.equals(url)) {
				throw new IllegalStateException(
						"Transaction query-performance tests refuse any database other than expense_tracker_transaction_it");
			}
		}
		String selected = fixtureJdbc.queryForObject("SELECT DATABASE()", String.class);
		Integer port = fixtureJdbc.queryForObject("SELECT @@port", Integer.class);
		String version = fixtureJdbc.queryForObject("SELECT VERSION()", String.class);
		if (!APPROVED_DATABASE.equals(selected) || port == null || port != 3307) {
			throw new IllegalStateException(
					"Transaction query-performance tests refuse any database other than expense_tracker_transaction_it");
		}
		if (version == null || !version.startsWith("8.0.46")) {
			throw new IllegalStateException("Transaction query-performance tests require MySQL 8.0.46");
		}
	}

	private void requireEmptyIntegrationDatabase() {
		Integer users = fixtureJdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class);
		Integer categories = fixtureJdbc.queryForObject("SELECT COUNT(*) FROM categories", Integer.class);
		Integer transactions = fixtureJdbc.queryForObject("SELECT COUNT(*) FROM transactions", Integer.class);
		if (users == null || categories == null || transactions == null || users != 0 || categories != 0
				|| transactions != 0) {
			throw new IllegalStateException(
					"Transaction query-performance tests refuse to insert fixtures because the integration database is not empty");
		}
	}

	private List<Map<String, Object>> indexRows(String table) {
		return fixtureJdbc.queryForList("""
				SELECT INDEX_NAME, SEQ_IN_INDEX, COLUMN_NAME, NON_UNIQUE
				FROM information_schema.STATISTICS
				WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?
				ORDER BY INDEX_NAME, SEQ_IN_INDEX
				""", APPROVED_DATABASE, table);
	}

	private void assertIndexColumns(List<Map<String, Object>> rows, String indexName, List<String> columns) {
		assertThat(indexColumns(rows, indexName)).containsExactlyElementsOf(columns);
	}

	private List<String> indexColumns(List<Map<String, Object>> rows, String indexName) {
		return rows.stream()
				.filter(row -> indexName.equals(String.valueOf(row.get("INDEX_NAME"))))
				.sorted(Comparator.comparingInt(row -> ((Number) row.get("SEQ_IN_INDEX")).intValue()))
				.map(row -> String.valueOf(row.get("COLUMN_NAME")))
				.toList();
	}

	private String formatIndexes(List<Map<String, Object>> rows) {
		Map<String, List<String>> grouped = new LinkedHashMap<>();
		for (Map<String, Object> row : rows) {
			grouped.computeIfAbsent(String.valueOf(row.get("INDEX_NAME")), key -> new ArrayList<>())
					.add(String.valueOf(row.get("COLUMN_NAME")));
		}
		return grouped.toString();
	}

	private <T> CapturedWork<T> capture(SqlWork<T> work) {
		if (CAPTURE_SESSION.get() != null) {
			throw new IllegalStateException("Nested or overlapping SQL capture sessions are not allowed");
		}
		CaptureSession session = new CaptureSession();
		CAPTURE_SESSION.set(session);
		try {
			return new CapturedWork<>(work.run(), session.snapshot());
		}
		finally {
			session.close();
			CAPTURE_SESSION.remove();
		}
	}

	private CapturedWork<TimedPage> captureTimed(int page) {
		return capture(() -> {
			long started = System.nanoTime();
			TransactionPageResponse response = transactionService.getTransactions(ownerA.email(),
					filter(page, 20, null, null, null, null, null, null));
			long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
			return new TimedPage(response, elapsed);
		});
	}

	private void analyzeLookupCapture(String queryId, List<CapturedStatement> statements) throws Exception {
		assertThat(statements).as(queryId + " must capture JDBC statements").isNotEmpty();
		CapturedStatement lookup = requireStatement(queryId, statements, this::isTransactionLookupSql,
				"transaction lookup query");
		analyzeCaptured(queryId, statements, List.of(lookup));
	}

	private void analyzeListCapture(String queryId, List<CapturedStatement> statements, boolean requireCount)
			throws Exception {
		assertThat(statements).as(queryId + " must capture JDBC statements").isNotEmpty();
		CapturedStatement content = requireStatement(queryId, statements, this::isTransactionContentSql,
				"transaction content query");
		List<CapturedStatement> required = new ArrayList<>();
		required.add(content);
		if (requireCount) {
			CapturedStatement count = requireStatement(queryId, statements, this::isTransactionCountSql,
					"transaction count query");
			required.add(count);
		}
		analyzeCaptured(queryId, statements, required);
	}

	private CapturedStatement requireStatement(String queryId, List<CapturedStatement> statements,
			SqlPredicate predicate, String description) {
		List<CapturedStatement> matches = statements.stream().filter(statement -> predicate.test(statement.sql()))
				.toList();
		assertThat(matches).as(queryId + " must capture the actual " + description).isNotEmpty();
		return matches.get(0);
	}

	private void analyzeCaptured(String queryId, List<CapturedStatement> statements, List<CapturedStatement> required)
			throws Exception {
		int index = 0;
		for (CapturedStatement statement : statements) {
			index++;
			diagnose(queryId, "Captured SQL " + index, statement.sql());
			diagnose(queryId, "Bound parameters " + index, formatBindingsForReport(statement));
			if (!isEligibleDiagnosticSelect(statement.sql())) {
				throw new IllegalStateException(queryId + " captured SQL is not an eligible read-only diagnostic SELECT");
			}
		}
		int requiredIndex = 0;
		for (CapturedStatement statement : required) {
			requiredIndex++;
			explain(queryId + "-required-" + requiredIndex, statement);
		}
		int diagnosticIndex = 0;
		for (CapturedStatement statement : statements) {
			diagnosticIndex++;
			if (required.contains(statement)) {
				continue;
			}
			explain(queryId + "-captured-" + diagnosticIndex, statement);
		}
	}

	private void explain(String queryId, CapturedStatement statement) throws Exception {
		if (!isEligibleDiagnosticSelect(statement.sql())) {
			throw new IllegalStateException(queryId + " refused EXPLAIN for ineligible SQL");
		}
		statement.requireReplayableBindings();
		try (Connection connection = dataSource.getConnection();
				PreparedStatement json = connection.prepareStatement("EXPLAIN FORMAT=JSON " + statement.sql());
				PreparedStatement analyze = connection.prepareStatement("EXPLAIN ANALYZE " + statement.sql())) {
			json.setQueryTimeout(EXPLAIN_TIMEOUT_SECONDS);
			analyze.setQueryTimeout(EXPLAIN_TIMEOUT_SECONDS);
			statement.replay(json);
			statement.replay(analyze);
			String jsonPlan = readPlanText(json);
			String analyzePlan = readPlanText(analyze);
			assertThat(jsonPlan).as(queryId + " EXPLAIN FORMAT=JSON").isNotBlank();
			assertThat(analyzePlan).as(queryId + " EXPLAIN ANALYZE").isNotBlank();
			diagnose(queryId, "EXPLAIN FORMAT=JSON", jsonPlan);
			diagnose(queryId, "Plan fields", summarizePlan(jsonPlan));
			diagnose(queryId, "EXPLAIN ANALYZE", analyzePlan);
		}
	}

	private static String readPlanText(PreparedStatement statement) throws SQLException {
		StringBuilder plan = new StringBuilder();
		try (ResultSet resultSet = statement.executeQuery()) {
			boolean any = false;
			while (resultSet.next()) {
				any = true;
				if (plan.length() > 0) {
					plan.append('\n');
				}
				String value = resultSet.getString(1);
				plan.append(value == null ? "" : value);
			}
			if (!any) {
				throw new SQLException("EXPLAIN returned no plan rows");
			}
		}
		return plan.toString();
	}

	private String formatBindingsForReport(CapturedStatement statement) {
		List<String> formatted = new ArrayList<>();
		for (JdbcBinding binding : statement.bindingsInIndexOrder()) {
			formatted.add(binding.index() + ":" + binding.methodName() + "=" + redactBindingValue(binding));
		}
		return formatted.toString();
	}

	private String redactBindingValue(JdbcBinding binding) {
		if (binding.explicitNull()) {
			return "null";
		}
		Object value = binding.reportValue();
		if (value == null) {
			return "null";
		}
		if (value instanceof Number || value instanceof Boolean || value instanceof Date || value instanceof Timestamp
				|| value instanceof LocalDate || value instanceof LocalDateTime || value instanceof BigDecimal) {
			return String.valueOf(value);
		}
		if (value instanceof String text) {
			if ("INCOME".equals(text) || "EXPENSE".equals(text) || "USER".equals(text) || text.startsWith(EMAIL_PREFIX)
					|| text.startsWith("QP-") || text.startsWith("Exp-") || text.startsWith("Inc-")) {
				return text;
			}
			return "[redacted-string]";
		}
		if (value instanceof Calendar) {
			return "[calendar]";
		}
		return "[redacted-" + value.getClass().getSimpleName() + "]";
	}

	private String summarizePlan(String jsonPlan) throws Exception {
		JsonNode root = objectMapper.readTree(jsonPlan);
		List<String> observations = new ArrayList<>();
		collectPlanFields(root, observations);
		return observations.isEmpty() ? "unavailable" : String.join("; ", observations);
	}

	private void collectPlanFields(JsonNode node, List<String> observations) {
		if (node == null || node.isNull()) {
			return;
		}
		if (node.isObject()) {
			boolean tableNode = node.has("table_name") || node.has("access_type") || node.has("key")
					|| node.has("possible_keys") || node.has("rows_examined_per_scan") || node.has("filtered");
			if (tableNode) {
				observations.add("table=" + textOrUnavailable(node, "table_name")
						+ " access_type=" + textOrUnavailable(node, "access_type")
						+ " key=" + textOrUnavailable(node, "key")
						+ " possible_keys=" + textOrUnavailable(node, "possible_keys")
						+ " rows=" + firstAvailable(node, "rows_examined_per_scan", "rows")
						+ " filtered=" + textOrUnavailable(node, "filtered"));
			}
			if (node.has("using_filesort") || node.has("using_temporary_table")) {
				observations.add("using_filesort=" + textOrUnavailable(node, "using_filesort")
						+ " using_temporary_table=" + textOrUnavailable(node, "using_temporary_table"));
			}
			node.properties().forEach(entry -> collectPlanFields(entry.getValue(), observations));
		}
		else if (node.isArray()) {
			node.forEach(child -> collectPlanFields(child, observations));
		}
	}

	private static String firstAvailable(JsonNode node, String primary, String fallback) {
		if (node.has(primary) && !node.get(primary).isNull()) {
			return node.get(primary).toString();
		}
		return textOrUnavailable(node, fallback);
	}

	private static String textOrUnavailable(JsonNode node, String field) {
		return node.has(field) && !node.get(field).isNull() ? node.get(field).toString() : "unavailable";
	}

	private boolean isTransactionLookupSql(String sql) {
		String normalized = normalizeSql(sql);
		return isEligibleDiagnosticSelect(sql) && mentionsTransactions(normalized) && !isCountSql(normalized)
				&& !normalized.contains(" limit ");
	}

	private boolean isTransactionContentSql(String sql) {
		String normalized = normalizeSql(sql);
		return isEligibleDiagnosticSelect(sql) && mentionsTransactions(normalized) && !isCountSql(normalized)
				&& (normalized.contains(" limit ") || normalized.contains(" order by "));
	}

	private boolean isTransactionCountSql(String sql) {
		String normalized = normalizeSql(sql);
		return isEligibleDiagnosticSelect(sql) && mentionsTransactions(normalized) && isCountSql(normalized);
	}

	private static boolean mentionsTransactions(String normalizedSql) {
		return normalizedSql.contains(" transactions ") || normalizedSql.contains(" transactions,")
				|| normalizedSql.endsWith(" transactions") || normalizedSql.contains("`transactions`");
	}

	private static boolean isEligibleDiagnosticSelect(String sql) {
		if (sql == null || sql.isBlank()) {
			return false;
		}
		String normalized = normalizeSql(sql);
		if (normalized.endsWith(";")) {
			normalized = normalized.substring(0, normalized.length() - 1).trim();
		}
		if (normalized.contains(";")) {
			return false;
		}
		if (normalized.contains("--") || normalized.contains("/*") || normalized.contains("*/")
				|| normalized.contains("#")) {
			return false;
		}
		if (!normalized.startsWith("select ")) {
			return false;
		}
		if (normalized.contains(" for update") || normalized.contains(" lock in share mode")
				|| normalized.contains(" for share") || normalized.contains(" into outfile")
				|| normalized.contains(" into dumpfile") || normalized.contains(" into ")) {
			return false;
		}
		return !normalized.startsWith("insert ") && !normalized.startsWith("update ") && !normalized.startsWith("delete ")
				&& !normalized.startsWith("alter ") && !normalized.startsWith("drop ") && !normalized.startsWith("truncate ")
				&& !normalized.startsWith("create ");
	}

	private static String normalizeSql(String sql) {
		return sql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
	}

	private static boolean isCountSql(String sql) {
		return normalizeSql(sql).contains("count(");
	}

	private String summarizeOrderBy(List<CapturedStatement> statements) {
		return statements.stream()
				.map(CapturedStatement::sql)
				.filter(sql -> normalizeSql(sql).contains("order by"))
				.findFirst()
				.orElse("unavailable");
	}

	private void assertPage(TransactionPageResponse page, List<FixtureRow> expected, int pageNumber, int size,
			long totalElements) {
		int from = Math.min(pageNumber * size, expected.size());
		int to = Math.min(from + size, expected.size());
		List<FixtureRow> slice = expected.subList(from, to);
		assertThat(page.page()).isEqualTo(pageNumber);
		assertThat(page.size()).isEqualTo(size);
		assertThat(page.totalElements()).isEqualTo(totalElements);
		assertThat(page.totalPages()).isEqualTo((int) Math.ceil(totalElements / (double) size));
		assertThat(page.first()).isEqualTo(pageNumber == 0);
		assertThat(page.last()).isEqualTo(pageNumber >= page.totalPages() - 1);
		assertThat(page.content()).extracting(TransactionResponse::id)
				.containsExactlyElementsOf(slice.stream().map(FixtureRow::id).toList());
		for (int index = 0; index < slice.size(); index++) {
			TransactionResponse actual = page.content().get(index);
			FixtureRow row = slice.get(index);
			assertThat(actual.amount()).isEqualByComparingTo(row.amount());
			assertThat(actual.type()).isEqualTo(row.type());
			assertThat(actual.description()).isEqualTo(row.description());
			assertThat(actual.transactionDate()).isEqualTo(row.transactionDate());
			assertThat(actual.categoryId()).isEqualTo(row.categoryId());
			assertThat(actual.categoryName()).isEqualTo(row.categoryName());
		}
	}

	private void assertOwnerScope(TransactionPageResponse page, Owner owner) {
		List<Long> ownedIds = rowsFor(owner).stream().map(FixtureRow::id).toList();
		assertThat(page.content()).extracting(TransactionResponse::id).allMatch(ownedIds::contains);
	}

	private void assertTiedAmountOrder(List<TransactionResponse> content, boolean ascending) {
		for (int index = 1; index < content.size(); index++) {
			TransactionResponse previous = content.get(index - 1);
			TransactionResponse current = content.get(index);
			int amountCompare = previous.amount().compareTo(current.amount());
			if (ascending) {
				assertThat(amountCompare).isLessThanOrEqualTo(0);
			}
			else {
				assertThat(amountCompare).isGreaterThanOrEqualTo(0);
			}
			if (amountCompare == 0) {
				assertThat(previous.id()).isGreaterThan(current.id());
			}
		}
	}

	private List<FixtureRow> rowsFor(Owner owner) {
		return fixtureRows.stream().filter(row -> row.userId() == owner.userId()).toList();
	}

	private List<FixtureRow> filterRows(List<FixtureRow> rows, TransactionType type, Long categoryId, LocalDate start,
			LocalDate end) {
		return rows.stream()
				.filter(row -> type == null || row.type() == type)
				.filter(row -> categoryId == null || row.categoryId() == categoryId)
				.filter(row -> start == null || !row.transactionDate().isBefore(start))
				.filter(row -> end == null || !row.transactionDate().isAfter(end))
				.toList();
	}

	private List<FixtureRow> sorted(List<FixtureRow> rows, Comparator<FixtureRow> comparator) {
		return rows.stream().sorted(comparator).toList();
	}

	private static Comparator<FixtureRow> defaultOrder() {
		return Comparator.comparing(FixtureRow::transactionDate).reversed()
				.thenComparing(Comparator.comparingLong(FixtureRow::id).reversed());
	}

	private static Comparator<FixtureRow> amountOrder(boolean ascending) {
		Comparator<FixtureRow> amount = Comparator.comparing(FixtureRow::amount);
		if (!ascending) {
			amount = amount.reversed();
		}
		return amount.thenComparing(Comparator.comparingLong(FixtureRow::id).reversed());
	}

	private static Comparator<FixtureRow> createdAtOrder(boolean ascending) {
		Comparator<FixtureRow> createdAt = Comparator.comparing(FixtureRow::createdAt);
		if (!ascending) {
			createdAt = createdAt.reversed();
		}
		return createdAt.thenComparing(Comparator.comparingLong(FixtureRow::id).reversed());
	}

	private static TransactionFilter filter(Integer page, Integer size, TransactionType type, Long categoryId,
			LocalDate startDate, LocalDate endDate, String sortBy, String sortDirection) {
		return new TransactionFilter(page, size, type, categoryId, startDate, endDate, sortBy, sortDirection);
	}

	private int countByUser(String table, long userId) {
		String sql = switch (table) {
			case "categories" -> "SELECT COUNT(*) FROM categories WHERE user_id = ?";
			case "transactions" -> "SELECT COUNT(*) FROM transactions WHERE user_id = ?";
			default -> throw new IllegalArgumentException("Unsupported fixture count");
		};
		Integer count = fixtureJdbc.queryForObject(sql, Integer.class, userId);
		return count == null ? 0 : count;
	}

	private void resetReport() throws IOException {
		synchronized (REPORT_LOCK) {
			Files.createDirectories(REPORT_PATH.getParent());
			Files.writeString(REPORT_PATH, "Transaction query-performance diagnostic report" + System.lineSeparator(),
					StandardCharsets.UTF_8);
		}
	}

	private void diagnose(String queryId, String label, String value) throws IOException {
		String line = queryId + " | " + label + " | " + value + System.lineSeparator();
		synchronized (REPORT_LOCK) {
			System.out.print(line);
			Files.writeString(REPORT_PATH, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
					StandardOpenOption.APPEND);
		}
	}

	private static Object invokeDelegate(Object delegate, Method method, Object[] args) throws Throwable {
		try {
			return method.invoke(delegate, args);
		}
		catch (InvocationTargetException exception) {
			throw exception.getCause();
		}
	}

	private static int countPlaceholders(String sql) {
		int count = 0;
		boolean inSingleQuote = false;
		for (int index = 0; index < sql.length(); index++) {
			char current = sql.charAt(index);
			if (current == '\'') {
				inSingleQuote = !inSingleQuote;
			}
			else if (current == '?' && !inSingleQuote) {
				count++;
			}
		}
		return count;
	}

	private record Owner(String email, long userId, List<CategoryRef> categories, int transactionCount) {
	}

	private record CategoryRef(long id, String name, TransactionType type) {
	}

	private record FixtureRow(long id, long userId, long categoryId, String categoryName, BigDecimal amount,
			TransactionType type, String description, LocalDate transactionDate, LocalDateTime createdAt,
			LocalDateTime updatedAt) {
	}

	private record CapturedWork<T>(T value, List<CapturedStatement> statements) {
	}

	private record TimedPage(TransactionPageResponse page, long elapsedMillis) {
	}

	@FunctionalInterface
	private interface SqlWork<T> {
		T run();
	}

	@FunctionalInterface
	private interface SqlPredicate {
		boolean test(String sql);
	}

	private static final class CaptureSession {

		private final List<CapturedStatement> statements = new ArrayList<>();

		private boolean active = true;

		void record(CapturedStatement statement) {
			if (active) {
				statements.add(statement);
			}
		}

		List<CapturedStatement> snapshot() {
			return List.copyOf(statements);
		}

		void close() {
			active = false;
			statements.clear();
		}
	}

	private static final class CapturedStatement {

		private final String sql;

		private final Map<Integer, JdbcBinding> bindings;

		private final String unsupportedBinding;

		private CapturedStatement(String sql, Map<Integer, JdbcBinding> bindings, String unsupportedBinding) {
			this.sql = sql;
			this.bindings = bindings;
			this.unsupportedBinding = unsupportedBinding;
		}

		String sql() {
			return sql;
		}

		List<JdbcBinding> bindingsInIndexOrder() {
			List<JdbcBinding> ordered = new ArrayList<>();
			int max = bindings.keySet().stream().mapToInt(Integer::intValue).max().orElse(0);
			for (int index = 1; index <= max; index++) {
				JdbcBinding binding = bindings.get(index);
				if (binding != null) {
					ordered.add(binding);
				}
			}
			return ordered;
		}

		void requireReplayableBindings() {
			if (unsupportedBinding != null) {
				throw new IllegalStateException("Unsupported JDBC binding cannot be replayed: " + unsupportedBinding);
			}
			int placeholders = countPlaceholders(sql);
			for (int index = 1; index <= placeholders; index++) {
				if (!bindings.containsKey(index)) {
					throw new IllegalStateException("Missing JDBC binding for parameter " + index);
				}
			}
			if (bindings.size() != placeholders) {
				throw new IllegalStateException("Captured JDBC bindings do not match SQL placeholders");
			}
		}

		void replay(PreparedStatement statement) throws SQLException {
			requireReplayableBindings();
			for (int index = 1; index <= countPlaceholders(sql); index++) {
				bindings.get(index).replay(statement);
			}
		}
	}

	private static final class JdbcBinding {

		private final int index;

		private final String methodName;

		private final Class<?>[] parameterTypes;

		private final Object[] arguments;

		private final boolean explicitNull;

		private JdbcBinding(int index, String methodName, Class<?>[] parameterTypes, Object[] arguments,
				boolean explicitNull) {
			this.index = index;
			this.methodName = methodName;
			this.parameterTypes = parameterTypes;
			this.arguments = arguments;
			this.explicitNull = explicitNull;
		}

		int index() {
			return index;
		}

		String methodName() {
			return methodName;
		}

		boolean explicitNull() {
			return explicitNull;
		}

		Object reportValue() {
			if (explicitNull || arguments.length < 2) {
				return null;
			}
			return arguments[1];
		}

		void replay(PreparedStatement statement) throws SQLException {
			try {
				Method method = PreparedStatement.class.getMethod(methodName, parameterTypes);
				method.invoke(statement, arguments);
			}
			catch (InvocationTargetException exception) {
				Throwable cause = exception.getCause();
				if (cause instanceof SQLException sqlException) {
					throw sqlException;
				}
				throw new SQLException("Failed to replay JDBC binding " + methodName, cause);
			}
			catch (ReflectiveOperationException exception) {
				throw new SQLException("Non-replayable JDBC binding " + methodName, exception);
			}
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class SqlCaptureConfiguration {

		@Bean
		static BeanPostProcessor capturingDataSourcePostProcessor() {
			return new BeanPostProcessor() {
				@Override
				public Object postProcessAfterInitialization(Object bean, String beanName) {
					if (bean instanceof DataSource dataSource && !(bean instanceof CapturingDataSource)) {
						return new CapturingDataSource(dataSource);
					}
					return bean;
				}
			};
		}
	}

	private static final class CapturingDataSource implements DataSource, AutoCloseable {

		private final DataSource delegate;

		private CapturingDataSource(DataSource delegate) {
			this.delegate = delegate;
		}

		@Override
		public Connection getConnection() throws SQLException {
			return wrap(delegate.getConnection());
		}

		@Override
		public Connection getConnection(String username, String password) throws SQLException {
			return wrap(delegate.getConnection(username, password));
		}

		private Connection wrap(Connection connection) {
			return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
					new Class<?>[] { Connection.class }, new CapturingConnection(connection));
		}

		@Override
		public <T> T unwrap(Class<T> iface) throws SQLException {
			if (iface.isInstance(this)) {
				return iface.cast(this);
			}
			throw new SQLException("CapturingDataSource does not unwrap to " + iface.getName());
		}

		@Override
		public boolean isWrapperFor(Class<?> iface) {
			return iface.isInstance(this);
		}

		@Override
		public java.io.PrintWriter getLogWriter() throws SQLException {
			return delegate.getLogWriter();
		}

		@Override
		public void setLogWriter(java.io.PrintWriter out) throws SQLException {
			delegate.setLogWriter(out);
		}

		@Override
		public void setLoginTimeout(int seconds) throws SQLException {
			delegate.setLoginTimeout(seconds);
		}

		@Override
		public int getLoginTimeout() throws SQLException {
			return delegate.getLoginTimeout();
		}

		@Override
		public java.util.logging.Logger getParentLogger() throws SQLFeatureNotSupportedException {
			return delegate.getParentLogger();
		}

		@Override
		public void close() throws Exception {
			if (delegate instanceof AutoCloseable closeable) {
				closeable.close();
			}
		}
	}

	private static final class CapturingConnection implements InvocationHandler {

		private final Connection delegate;

		private CapturingConnection(Connection delegate) {
			this.delegate = delegate;
		}

		@Override
		public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
			String name = method.getName();
			if ("unwrap".equals(name)) {
				Class<?> iface = (Class<?>) args[0];
				if (iface.isInstance(proxy)) {
					return proxy;
				}
				throw new SQLException("Capturing connection does not unwrap to " + iface.getName());
			}
			if ("isWrapperFor".equals(name)) {
				return ((Class<?>) args[0]).isInstance(proxy);
			}
			Object result = invokeDelegate(delegate, method, args);
			if (result instanceof PreparedStatement prepared && args != null && args.length > 0
					&& args[0] instanceof String sql && name.startsWith("prepare")) {
				return Proxy.newProxyInstance(PreparedStatement.class.getClassLoader(),
						new Class<?>[] { PreparedStatement.class }, new CapturingPreparedStatement(prepared, sql));
			}
			return result;
		}
	}

	private static final class CapturingPreparedStatement implements InvocationHandler {

		private final PreparedStatement delegate;

		private final String sql;

		private final Map<Integer, JdbcBinding> bindings = new LinkedHashMap<>();

		private String unsupportedBinding;

		private CapturingPreparedStatement(PreparedStatement delegate, String sql) {
			this.delegate = delegate;
			this.sql = sql;
		}

		@Override
		public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
			String name = method.getName();
			if ("unwrap".equals(name)) {
				Class<?> iface = (Class<?>) args[0];
				if (iface.isInstance(proxy)) {
					return proxy;
				}
				throw new SQLException("Capturing statement does not unwrap to " + iface.getName());
			}
			if ("isWrapperFor".equals(name)) {
				return ((Class<?>) args[0]).isInstance(proxy);
			}
			Object result = invokeDelegate(delegate, method, args);
			if ("clearParameters".equals(name)) {
				bindings.clear();
				unsupportedBinding = null;
			}
			else if (UNSUPPORTED_SETTERS.contains(name)) {
				unsupportedBinding = name;
			}
			else if (SUPPORTED_SETTERS.contains(name) && args != null && args.length >= 1
					&& args[0] instanceof Integer index) {
				bindings.put(index, new JdbcBinding(index, name, method.getParameterTypes(), copyArguments(args),
						"setNull".equals(name)));
			}
			if (name.startsWith("execute")) {
				CaptureSession session = CAPTURE_SESSION.get();
				if (session != null) {
					session.record(new CapturedStatement(sql, new LinkedHashMap<>(bindings), unsupportedBinding));
				}
			}
			return result;
		}

		private static Object[] copyArguments(Object[] args) {
			return Arrays.copyOf(args, args.length);
		}
	}

}
