package com.expensetracker.mysql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.dto.request.CategoryCreateRequest;
import com.expensetracker.dto.request.CategoryUpdateRequest;
import com.expensetracker.dto.request.TransactionRequest;
import com.expensetracker.dto.response.CategoryResponse;
import com.expensetracker.dto.response.TransactionPageResponse;
import com.expensetracker.dto.response.TransactionResponse;
import com.expensetracker.entity.Role;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;
import com.expensetracker.exception.CategoryInUseException;
import com.expensetracker.exception.CategoryNotFoundException;
import com.expensetracker.exception.InvalidTransactionFilterException;
import com.expensetracker.exception.InvalidTransactionRequestException;
import com.expensetracker.exception.TransactionNotFoundException;
import com.expensetracker.exception.TransactionTypeMismatchException;
import com.expensetracker.repository.CategoryRepository;
import com.expensetracker.repository.TransactionRepository;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.service.CategoryService;
import com.expensetracker.service.TransactionService;
import com.expensetracker.validation.TransactionDateRules;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("mysql-transaction-it")
@ContextConfiguration(initializers = MySqlTransactionIntegrationSafetyInitializer.class)
@EnabledIfEnvironmentVariable(named = "MYSQL_TRANSACTION_IT", matches = "true")
class TransactionMySqlIntegrationTest {

	private static final String APPROVED_DATABASE = "expense_tracker_transaction_it";

	private static final String EMAIL_PREFIX = "phase5-mysql-it-";

	private static final String PASSWORD = "Password1!";

	private static final LocalDate TX_DATE = LocalDate.of(2026, 12, 16);

	@Autowired
	private Environment environment;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private TransactionService transactionService;

	@Autowired
	private CategoryService categoryService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private TransactionRepository transactionRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private Clock clock;

	private TransactionTemplate transactionTemplate;

	private final List<Fixture> fixtures = new ArrayList<>();

	private final List<Long> extraTransactionIds = new ArrayList<>();

	@BeforeEach
	void setUp() throws SQLException {
		transactionTemplate = new TransactionTemplate(transactionManager);
		requireApprovedDatabase();
	}

	@AfterEach
	void deleteFixtures() throws SQLException {
		requireApprovedDatabase();
		List<Fixture> pending = List.copyOf(fixtures);
		List<Long> extraIds = List.copyOf(extraTransactionIds);
		transactionTemplate.executeWithoutResult(status -> {
			for (Long transactionId : extraIds) {
				jdbcTemplate.update("DELETE FROM transactions WHERE id = ?", transactionId);
			}
			for (Fixture fixture : pending) {
				User user = userRepository.findByEmail(fixture.email()).orElse(null);
				if (user == null) {
					continue;
				}
				jdbcTemplate.update("DELETE FROM transactions WHERE user_id = ?", user.getId());
			}
			for (Fixture fixture : pending) {
				User user = userRepository.findByEmail(fixture.email()).orElse(null);
				if (user == null) {
					continue;
				}
				jdbcTemplate.update("DELETE FROM categories WHERE user_id = ?", user.getId());
				jdbcTemplate.update("DELETE FROM users WHERE id = ?", user.getId());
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
		for (Long transactionId : extraIds) {
			assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM transactions WHERE id = ?", Integer.class,
					transactionId)).isZero();
		}
		fixtures.clear();
		extraTransactionIds.clear();
	}

	@Test
	void mi01_approvedDatabaseSelection() throws SQLException {
		try (Connection connection = dataSource.getConnection()) {
			assertThat(connection.getMetaData().getDatabaseProductName())
					.as("database product must be MySQL")
					.containsIgnoringCase("MySQL");
			assertThat(connection.getMetaData().getDatabaseProductName())
					.as("database product must not be H2")
					.doesNotContainIgnoringCase("H2");
			assertThat(connection.getCatalog()).isEqualTo(APPROVED_DATABASE);
			String url = connection.getMetaData().getURL();
			assertThat(url).startsWith(MySqlTransactionIntegrationSafetyInitializer.APPROVED_URL);
			assertThat(url).contains("localhost:3307");
			assertThat(url).contains(APPROVED_DATABASE);
			assertThat(url).doesNotContain("?");
			assertThat(url).doesNotContain("@");
		}
		assertThat(jdbcTemplate.queryForObject("SELECT DATABASE()", String.class)).isEqualTo(APPROVED_DATABASE);
		assertThat(environment.acceptsProfiles(Profiles.of("mysql-transaction-it"))).isTrue();
		assertThat(environment.getActiveProfiles()).contains("mysql-transaction-it");
	}

	@Test
	void mi02_financialAmountColumnDefinition() {
		Map<String, Object> amount = jdbcTemplate.queryForMap("""
				SELECT DATA_TYPE, NUMERIC_PRECISION, NUMERIC_SCALE, IS_NULLABLE
				FROM INFORMATION_SCHEMA.COLUMNS
				WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'transactions' AND COLUMN_NAME = 'amount'
				""");
		assertThat(String.valueOf(amount.get("DATA_TYPE")).toLowerCase(Locale.ROOT))
				.as("transactions.amount DATA_TYPE")
				.isEqualTo("decimal");
		assertThat(((Number) amount.get("NUMERIC_PRECISION")).intValue())
				.as("transactions.amount NUMERIC_PRECISION")
				.isEqualTo(15);
		assertThat(((Number) amount.get("NUMERIC_SCALE")).intValue())
				.as("transactions.amount NUMERIC_SCALE")
				.isEqualTo(2);
		assertThat(amount.get("IS_NULLABLE")).as("transactions.amount IS_NULLABLE").isEqualTo("NO");
	}

	@Test
	void mi03_transactionSchemaIntegrity() {
		Map<String, Map<String, Object>> columns = columns("transactions");
		assertThat(columns.keySet()).contains("id", "amount", "type", "description", "transaction_date", "user_id",
				"category_id", "created_at", "updated_at");
		assertThat(columns.get("transaction_date").get("dataType")).as("transaction_date DATA_TYPE").isEqualTo("date");
		assertThat(columns.get("amount").get("nullable")).isEqualTo("NO");
		assertThat(columns.get("type").get("nullable")).isEqualTo("NO");
		assertThat(columns.get("transaction_date").get("nullable")).isEqualTo("NO");
		assertThat(columns.get("user_id").get("nullable")).isEqualTo("NO");
		assertThat(columns.get("category_id").get("nullable")).isEqualTo("NO");
		assertThat(columns.get("created_at").get("nullable")).isEqualTo("NO");
		assertThat(columns.get("updated_at").get("nullable")).isEqualTo("NO");
		assertThat(columns.get("description").get("nullable")).isEqualTo("YES");
		assertTypeSupportsIncomeAndExpense(columns.get("type"));

		List<String> foreignKeys = jdbcTemplate.query("""
				SELECT COLUMN_NAME, REFERENCED_TABLE_NAME, REFERENCED_COLUMN_NAME
				FROM information_schema.KEY_COLUMN_USAGE
				WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'transactions' AND REFERENCED_TABLE_NAME IS NOT NULL
				""", (rs, row) -> rs.getString("COLUMN_NAME").toLowerCase(Locale.ROOT) + "->"
				+ rs.getString("REFERENCED_TABLE_NAME").toLowerCase(Locale.ROOT) + "."
				+ rs.getString("REFERENCED_COLUMN_NAME").toLowerCase(Locale.ROOT));
		assertThat(foreignKeys).contains("user_id->users.id", "category_id->categories.id");
	}

	@Test
	void mi04_createExpenseTransaction() {
		Fixture owner = persistOwner();
		TransactionResponse created = transactionService.createTransaction(owner.email(),
				request("25.50", TransactionType.EXPENSE, "Lunch", TX_DATE, owner.foodId()));

		Map<String, Object> row = transactionRow(created.id());
		assertThat(created.amount()).isInstanceOf(BigDecimal.class).isEqualByComparingTo("25.50");
		assertThat(row.get("amount")).isEqualTo(new BigDecimal("25.50"));
		assertThat(row.get("type")).isEqualTo("EXPENSE");
		assertThat(row.get("description")).isEqualTo("Lunch");
		assertThat(row.get("transaction_date")).isEqualTo(TX_DATE.toString());
		assertThat(row.get("user_id")).isEqualTo(owner.userId());
		assertThat(row.get("category_id")).isEqualTo(owner.foodId());
		assertThat(row.get("created_at")).isNotNull();
		assertThat(row.get("updated_at")).isNotNull();
		assertThat(created.categoryName()).isEqualTo("Food");
		assertThat(created.createdAt()).isNotNull();
		assertThat(created.updatedAt()).isNotNull();
	}

	@Test
	void mi05_createIncomeTransaction() {
		Fixture owner = persistOwner();
		TransactionResponse created = transactionService.createTransaction(owner.email(),
				request("1000.00", TransactionType.INCOME, "Pay", TX_DATE, owner.salaryId()));

		Map<String, Object> row = transactionRow(created.id());
		assertThat(created.type()).isEqualTo(TransactionType.INCOME);
		assertThat(created.amount()).isEqualByComparingTo("1000.00");
		assertThat(created.categoryId()).isEqualTo(owner.salaryId());
		assertThat(created.categoryName()).isEqualTo("Salary");
		assertThat(row.get("type")).isEqualTo("INCOME");
		assertThat(row.get("amount")).isEqualTo(new BigDecimal("1000.00"));
		assertThat(row.get("category_id")).isEqualTo(owner.salaryId());
		assertThat(row.get("user_id")).isEqualTo(owner.userId());
	}

	@Test
	void mi06_minimumAmountPrecision() {
		Fixture owner = persistOwner();
		TransactionResponse created = create(owner, "0.01", TransactionType.EXPENSE, owner.foodId(), TX_DATE);
		assertThat(created.amount()).isEqualByComparingTo("0.01");
		assertThat(jdbcAmount(created.id())).isEqualByComparingTo("0.01");
		assertThat(jdbcAmount(created.id()).scale()).isEqualTo(2);
	}

	@Test
	void mi07_maximumAmountPrecision() {
		Fixture owner = persistOwner();
		TransactionResponse created = create(owner, "9999999999999.99", TransactionType.EXPENSE, owner.foodId(),
				TX_DATE);
		assertThat(created.amount()).isEqualByComparingTo("9999999999999.99");
		assertThat(jdbcAmount(created.id())).isEqualByComparingTo("9999999999999.99");
		assertThat(jdbcAmount(created.id()).toPlainString()).isEqualTo("9999999999999.99");
	}

	@Test
	void mi08_decimalNormalizationAndScale() {
		Fixture owner = persistOwner();
		TransactionResponse whole = create(owner, "100", TransactionType.EXPENSE, owner.foodId(), TX_DATE);
		TransactionResponse oneDecimal = create(owner, "100.5", TransactionType.EXPENSE, owner.foodId(), TX_DATE);
		TransactionResponse twoDecimals = create(owner, "100.50", TransactionType.EXPENSE, owner.foodId(), TX_DATE);

		assertThat(whole.amount()).isEqualByComparingTo("100");
		assertThat(oneDecimal.amount()).isEqualByComparingTo("100.5");
		assertThat(twoDecimals.amount()).isEqualByComparingTo("100.50");
		assertThat(jdbcAmount(whole.id())).isEqualByComparingTo("100.00");
		assertThat(jdbcAmount(oneDecimal.id())).isEqualByComparingTo("100.50");
		assertThat(jdbcAmount(twoDecimals.id())).isEqualByComparingTo("100.50");
		assertThat(jdbcAmount(whole.id()).scale()).isEqualTo(2);
		assertThat(jdbcAmount(oneDecimal.id()).scale()).isEqualTo(2);
		assertThat(jdbcAmount(twoDecimals.id()).scale()).isEqualTo(2);
	}

	@Test
	void mi09_nullableDescription() {
		Fixture owner = persistOwner();
		TransactionResponse nullDescription = transactionService.createTransaction(owner.email(),
				request("11.00", TransactionType.EXPENSE, null, TX_DATE, owner.foodId()));
		TransactionResponse blankDescription = transactionService.createTransaction(owner.email(),
				request("12.00", TransactionType.EXPENSE, "   ", TX_DATE, owner.foodId()));

		assertThat(nullDescription.description()).isNull();
		assertThat(blankDescription.description()).isNull();
		assertThat(transactionRow(nullDescription.id()).get("description")).isNull();
		assertThat(transactionRow(blankDescription.id()).get("description")).isNull();
	}

	@Test
	void mi10_unicodeDescriptionPersistence() {
		Fixture owner = persistOwner();
		String unicode = "  Café Mumbai — 東京 ₹  ";
		TransactionResponse created = transactionService.createTransaction(owner.email(),
				request("18.00", TransactionType.EXPENSE, unicode, TX_DATE, owner.foodId()));

		assertThat(created.description()).isEqualTo("Café Mumbai — 東京 ₹");
		assertThat(transactionRow(created.id()).get("description")).isEqualTo("Café Mumbai — 東京 ₹");
	}

	@Test
	void mi11_duplicateLegitimateTransactions() {
		Fixture owner = persistOwner();
		TransactionResponse first = transactionService.createTransaction(owner.email(),
				request("25.50", TransactionType.EXPENSE, "Lunch", TX_DATE, owner.foodId()));
		TransactionResponse second = transactionService.createTransaction(owner.email(),
				request("25.50", TransactionType.EXPENSE, "Lunch", TX_DATE, owner.foodId()));

		assertThat(first.id()).isNotEqualTo(second.id());
		assertThat(transactionRow(first.id()).get("amount")).isEqualTo(new BigDecimal("25.50"));
		assertThat(transactionRow(second.id()).get("amount")).isEqualTo(new BigDecimal("25.50"));
		assertThat(countByUser("transactions", owner.userId())).isEqualTo(2);
	}

	@Test
	void mi12_foreignCategoryCreationRejected() {
		Fixture ownerA = persistOwner();
		Fixture ownerB = persistOwner();

		assertThatThrownBy(() -> transactionService.createTransaction(ownerA.email(),
				request("10.00", TransactionType.EXPENSE, "Lunch", TX_DATE, ownerB.foodId())))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage("Category not found");
		assertThat(countByUser("transactions", ownerA.userId())).isZero();
	}

	@Test
	void mi13_missingCategoryCreationRejected() {
		Fixture owner = persistOwner();
		long missingCategoryId = unusedId("categories");

		assertThatThrownBy(() -> transactionService.createTransaction(owner.email(),
				request("10.00", TransactionType.EXPENSE, "Lunch", TX_DATE, missingCategoryId)))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage("Category not found");
		assertThat(countByUser("transactions", owner.userId())).isZero();
	}

	@Test
	void mi14_categoryTypeMismatchRejected() {
		Fixture owner = persistOwner();

		assertThatThrownBy(() -> transactionService.createTransaction(owner.email(),
				request("10.00", TransactionType.INCOME, "Pay", TX_DATE, owner.foodId())))
				.isInstanceOf(TransactionTypeMismatchException.class)
				.hasMessage("Transaction type must match category type");
		assertThatThrownBy(() -> transactionService.createTransaction(owner.email(),
				request("10.00", TransactionType.EXPENSE, "Lunch", TX_DATE, owner.salaryId())))
				.isInstanceOf(TransactionTypeMismatchException.class)
				.hasMessage("Transaction type must match category type");
		assertThat(countByUser("transactions", owner.userId())).isZero();
	}

	@Test
	void mi15_invalidFinancialAmountRejected() {
		Fixture owner = persistOwner();
		assertRejectedAmount(owner, "0");
		assertRejectedAmount(owner, "-1.00");
		assertRejectedAmount(owner, "10.123");
		assertRejectedAmount(owner, "10000000000000.00");
		assertThat(countByUser("transactions", owner.userId())).isZero();
	}

	@Test
	void mi16_invalidTransactionDateRejected() {
		Fixture owner = persistOwner();
		LocalDate tomorrow = TransactionDateRules.utcToday(clock).plusDays(1);
		LocalDate beforeMinimum = LocalDate.of(999, 12, 31);

		assertThatThrownBy(() -> transactionService.createTransaction(owner.email(),
				request("10.00", TransactionType.EXPENSE, "Lunch", tomorrow, owner.foodId())))
				.isInstanceOf(InvalidTransactionRequestException.class);
		assertThatThrownBy(() -> transactionService.createTransaction(owner.email(),
				request("10.00", TransactionType.EXPENSE, "Lunch", beforeMinimum, owner.foodId())))
				.isInstanceOf(InvalidTransactionRequestException.class);
		assertThat(countByUser("transactions", owner.userId())).isZero();
		assertThat(clock.getZone()).isEqualTo(ZoneOffset.UTC);
	}

	@Test
	void mi17_ownerScopedIndividualRetrieval() {
		Fixture owner = persistOwner();
		TransactionResponse created = transactionService.createTransaction(owner.email(),
				request("25.50", TransactionType.EXPENSE, "Lunch", TX_DATE, owner.foodId()));

		TransactionResponse retrieved = transactionService.getTransaction(owner.email(), created.id());
		assertThat(retrieved.id()).isEqualTo(created.id());
		assertThat(retrieved.amount()).isInstanceOf(BigDecimal.class).isEqualByComparingTo("25.50");
		assertThat(retrieved.type()).isEqualTo(TransactionType.EXPENSE);
		assertThat(retrieved.description()).isEqualTo("Lunch");
		assertThat(retrieved.transactionDate()).isEqualTo(TX_DATE);
		assertThat(retrieved.categoryId()).isEqualTo(owner.foodId());
		assertThat(retrieved.categoryName()).isEqualTo("Food");
		assertThat(retrieved.createdAt()).isEqualTo(created.createdAt());
		assertThat(retrieved.updatedAt()).isEqualTo(created.updatedAt());
	}

	@Test
	void mi18_foreignAndMissingTransactionRetrieval() {
		Fixture ownerA = persistOwner();
		Fixture ownerB = persistOwner();
		TransactionResponse created = create(ownerA, "25.50", TransactionType.EXPENSE, ownerA.foodId(), TX_DATE);
		long missingId = unusedId("transactions");

		assertThatThrownBy(() -> transactionService.getTransaction(ownerB.email(), created.id()))
				.isInstanceOf(TransactionNotFoundException.class)
				.hasMessage("Transaction not found");
		assertThatThrownBy(() -> transactionService.getTransaction(ownerA.email(), missingId))
				.isInstanceOf(TransactionNotFoundException.class)
				.hasMessage("Transaction not found");
	}

	@Test
	void mi19_ownerScopedTransactionList() {
		Fixture ownerA = persistOwner();
		Fixture ownerB = persistOwner();
		TransactionResponse owned = create(ownerA, "10.00", TransactionType.EXPENSE, ownerA.foodId(), TX_DATE);
		create(ownerB, "20.00", TransactionType.EXPENSE, ownerB.foodId(), TX_DATE);
		create(ownerB, "30.00", TransactionType.INCOME, ownerB.salaryId(), TX_DATE);

		TransactionPageResponse pageA = transactionService.getTransactions(ownerA.email(), TransactionFilter.defaults());
		TransactionPageResponse pageB = transactionService.getTransactions(ownerB.email(), TransactionFilter.defaults());
		assertThat(pageA.content()).extracting(TransactionResponse::id).containsExactly(owned.id());
		assertThat(pageA.totalElements()).isEqualTo(1);
		assertThat(pageB.totalElements()).isEqualTo(2);
		assertThat(pageB.content()).extracting(TransactionResponse::id).doesNotContain(owned.id());
	}

	@Test
	void mi20_corruptedCrossOwnerCategoryAssociation() {
		Fixture ownerA = persistOwner();
		Fixture ownerB = persistOwner();
		TransactionResponse created = create(ownerA, "22.00", TransactionType.EXPENSE, ownerA.foodId(), TX_DATE);
		jdbcTemplate.update("UPDATE transactions SET category_id = ? WHERE id = ? AND user_id = ?", ownerB.foodId(),
				created.id(), ownerA.userId());
		extraTransactionIds.add(created.id());

		assertThatThrownBy(() -> transactionService.getTransaction(ownerA.email(), created.id()))
				.isInstanceOf(TransactionNotFoundException.class)
				.hasMessage("Transaction not found");
		assertThat(transactionService.getTransactions(ownerA.email(), TransactionFilter.defaults()).content())
				.extracting(TransactionResponse::id)
				.doesNotContain(created.id());
		assertThatThrownBy(() -> transactionService.updateTransaction(ownerA.email(), created.id(),
				request("23.00", TransactionType.EXPENSE, "Changed", TX_DATE, ownerA.foodId())))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThatThrownBy(() -> transactionService.deleteTransaction(ownerA.email(), created.id()))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThat(transactionRepository.existsByCategoryId(ownerB.foodId())).isTrue();
		assertThat(transactionRow(created.id()).get("category_id")).isEqualTo(ownerB.foodId());
		assertThat(transactionRow(created.id()).get("amount")).isEqualTo(new BigDecimal("22.00"));
	}

	@Test
	void mi21_typeFiltering() {
		Fixture owner = persistOwner();
		TransactionResponse expense = create(owner, "10.00", TransactionType.EXPENSE, owner.foodId(), TX_DATE);
		TransactionResponse income = create(owner, "20.00", TransactionType.INCOME, owner.salaryId(), TX_DATE);

		assertThat(ids(owner.email(), filter(null, TransactionType.INCOME, null, null, null, null, null)))
				.containsExactly(income.id());
		assertThat(ids(owner.email(), filter(null, TransactionType.EXPENSE, null, null, null, null, null)))
				.containsExactly(expense.id());
	}

	@Test
	void mi22_categoryFiltering() {
		Fixture owner = persistOwner();
		Fixture other = persistOwner();
		TransactionResponse food = create(owner, "10.00", TransactionType.EXPENSE, owner.foodId(), TX_DATE);
		create(owner, "20.00", TransactionType.EXPENSE, owner.travelId(), TX_DATE);

		assertThat(ids(owner.email(), filter(null, null, owner.foodId(), null, null, null, null)))
				.containsExactly(food.id());
		assertThat(transactionService.getTransactions(owner.email(),
				filter(null, null, unusedId("categories"), null, null, null, null)).content()).isEmpty();
		assertThat(transactionService.getTransactions(owner.email(),
				filter(null, null, other.foodId(), null, null, null, null)).content()).isEmpty();
	}

	@Test
	void mi23_inclusiveDateRange() {
		Fixture owner = persistOwner();
		TransactionResponse before = create(owner, "10.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 9));
		TransactionResponse start = create(owner, "11.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 10));
		TransactionResponse inside = create(owner, "12.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 12));
		TransactionResponse end = create(owner, "13.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 14));
		TransactionResponse after = create(owner, "14.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 15));

		List<Long> ranged = ids(owner.email(), filter(null, null, null, LocalDate.of(2026, 12, 10),
				LocalDate.of(2026, 12, 14), null, null));
		assertThat(ranged).containsExactly(end.id(), inside.id(), start.id());
		assertThat(ranged).doesNotContain(before.id(), after.id());
	}

	@Test
	void mi24_combinedFilters() {
		Fixture owner = persistOwner();
		TransactionResponse match = create(owner, "10.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 12));
		create(owner, "11.00", TransactionType.EXPENSE, owner.travelId(), LocalDate.of(2026, 12, 12));
		create(owner, "12.00", TransactionType.INCOME, owner.salaryId(), LocalDate.of(2026, 12, 12));
		create(owner, "13.00", TransactionType.EXPENSE, owner.foodId(), LocalDate.of(2026, 12, 9));
		create(owner, "14.00", TransactionType.EXPENSE, owner.foodId(), LocalDate.of(2026, 12, 15));

		assertThat(ids(owner.email(), filter(null, TransactionType.EXPENSE, owner.foodId(), LocalDate.of(2026, 12, 10),
				LocalDate.of(2026, 12, 14), null, null))).containsExactly(match.id());
	}

	@Test
	void mi25_defaultSortingAndPagination() {
		Fixture owner = persistOwner();
		TransactionResponse early = create(owner, "10.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 10));
		TransactionResponse late = create(owner, "20.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 15));
		TransactionResponse middle = create(owner, "30.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 12));

		TransactionPageResponse page = transactionService.getTransactions(owner.email(),
				new TransactionFilter(null, null, null, null, null, null, null, null));
		assertThat(page.page()).isEqualTo(0);
		assertThat(page.size()).isEqualTo(20);
		assertThat(page.content()).extracting(TransactionResponse::id)
				.containsExactly(late.id(), middle.id(), early.id());
		assertThat(page.totalElements()).isEqualTo(3);
		assertThat(page.totalPages()).isEqualTo(1);
		assertThat(page.first()).isTrue();
		assertThat(page.last()).isTrue();
	}

	@Test
	void mi26_explicitSupportedSorting() {
		Fixture owner = persistOwner();
		TransactionResponse first = create(owner, "10.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 10));
		TransactionResponse second = create(owner, "30.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 12));
		TransactionResponse third = create(owner, "20.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 14));
		setCreatedAt(first.id(), LocalDateTime.of(2026, 12, 10, 8, 0));
		setCreatedAt(second.id(), LocalDateTime.of(2026, 12, 11, 8, 0));
		setCreatedAt(third.id(), LocalDateTime.of(2026, 12, 12, 8, 0));

		assertThat(ids(owner.email(), filter(null, null, null, null, null, "transactionDate", "ASC")))
				.containsExactly(first.id(), second.id(), third.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "transactionDate", "DESC")))
				.containsExactly(third.id(), second.id(), first.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "amount", "ASC")))
				.containsExactly(first.id(), third.id(), second.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "amount", "DESC")))
				.containsExactly(second.id(), third.id(), first.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "createdAt", "ASC")))
				.containsExactly(first.id(), second.id(), third.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "createdAt", "DESC")))
				.containsExactly(third.id(), second.id(), first.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "id", "ASC")))
				.containsExactly(first.id(), second.id(), third.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "id", "DESC")))
				.containsExactly(third.id(), second.id(), first.id());
	}

	@Test
	void mi27_equalValueSecondarySorting() {
		Fixture owner = persistOwner();
		TransactionResponse lower = create(owner, "40.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 15));
		TransactionResponse higher = create(owner, "40.00", TransactionType.EXPENSE, owner.travelId(),
				LocalDate.of(2026, 12, 15));
		LocalDateTime sharedCreatedAt = LocalDateTime.of(2026, 12, 15, 8, 0);
		setCreatedAt(lower.id(), sharedCreatedAt);
		setCreatedAt(higher.id(), sharedCreatedAt);
		assertThat(higher.id()).isGreaterThan(lower.id());

		assertThat(ids(owner.email(), filter(null, null, null, null, null, "transactionDate", "ASC")))
				.containsExactly(higher.id(), lower.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "transactionDate", "DESC")))
				.containsExactly(higher.id(), lower.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "amount", "ASC")))
				.containsExactly(higher.id(), lower.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "amount", "DESC")))
				.containsExactly(higher.id(), lower.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "createdAt", "ASC")))
				.containsExactly(higher.id(), lower.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "createdAt", "DESC")))
				.containsExactly(higher.id(), lower.id());
	}

	@Test
	void mi28_stablePageBoundaries() {
		Fixture owner = persistOwner();
		List<Long> createdIds = new ArrayList<>();
		for (int index = 0; index < 5; index++) {
			createdIds.add(create(owner, "15.00", TransactionType.EXPENSE, owner.foodId(), TX_DATE).id());
		}
		List<Long> expected = createdIds.stream().sorted((left, right) -> Long.compare(right, left)).toList();

		TransactionPageResponse first = transactionService.getTransactions(owner.email(),
				new TransactionFilter(0, 2, null, null, null, null, null, null));
		TransactionPageResponse second = transactionService.getTransactions(owner.email(),
				new TransactionFilter(1, 2, null, null, null, null, null, null));
		TransactionPageResponse third = transactionService.getTransactions(owner.email(),
				new TransactionFilter(2, 2, null, null, null, null, null, null));

		List<Long> paged = new ArrayList<>();
		paged.addAll(first.content().stream().map(TransactionResponse::id).toList());
		paged.addAll(second.content().stream().map(TransactionResponse::id).toList());
		paged.addAll(third.content().stream().map(TransactionResponse::id).toList());
		assertThat(paged).containsExactlyElementsOf(expected);
		assertThat(paged).doesNotHaveDuplicates();
		assertThat(first.totalElements()).isEqualTo(5);
		assertThat(second.totalElements()).isEqualTo(5);
		assertThat(third.totalElements()).isEqualTo(5);
		assertThat(first.totalPages()).isEqualTo(3);
		assertThat(first.first()).isTrue();
		assertThat(third.last()).isTrue();
	}

	@Test
	void mi29_emptyAndOutOfRangePages() {
		Fixture emptyOwner = persistOwner();
		TransactionPageResponse empty = transactionService.getTransactions(emptyOwner.email(),
				TransactionFilter.defaults());
		assertThat(empty.content()).isEmpty();
		assertThat(empty.page()).isEqualTo(0);
		assertThat(empty.size()).isEqualTo(20);
		assertThat(empty.totalElements()).isZero();
		assertThat(empty.totalPages()).isZero();
		assertThat(empty.first()).isTrue();
		assertThat(empty.last()).isTrue();

		Fixture owner = persistOwner();
		create(owner, "10.00", TransactionType.EXPENSE, owner.foodId(), LocalDate.of(2026, 12, 10));
		create(owner, "20.00", TransactionType.EXPENSE, owner.foodId(), LocalDate.of(2026, 12, 11));
		create(owner, "30.00", TransactionType.EXPENSE, owner.foodId(), LocalDate.of(2026, 12, 12));
		TransactionPageResponse missing = transactionService.getTransactions(owner.email(),
				new TransactionFilter(9, 2, null, null, null, null, null, null));
		assertThat(missing.content()).isEmpty();
		assertThat(missing.page()).isEqualTo(9);
		assertThat(missing.size()).isEqualTo(2);
		assertThat(missing.totalElements()).isEqualTo(3);
		assertThat(missing.totalPages()).isEqualTo(2);
		assertThat(missing.first()).isFalse();
		assertThat(missing.last()).isTrue();
	}

	@Test
	void mi30_unsupportedSortingField() {
		Fixture owner = persistOwner();
		create(owner, "10.00", TransactionType.EXPENSE, owner.foodId(), TX_DATE);

		assertThatThrownBy(() -> transactionService.getTransactions(owner.email(),
				filter(null, null, null, null, null, "updatedAt", "DESC")))
				.isInstanceOf(InvalidTransactionFilterException.class)
				.hasMessage("Transaction filter is invalid");
		assertThatThrownBy(() -> transactionService.getTransactions(owner.email(),
				filter(null, null, null, null, null, "categoryName", "ASC")))
				.isInstanceOf(InvalidTransactionFilterException.class);
		assertThatThrownBy(() -> transactionService.getTransactions(owner.email(),
				filter(null, null, null, null, null, "user.password", "ASC")))
				.isInstanceOf(InvalidTransactionFilterException.class);
	}

	@Test
	void mi31_fullReplacementUpdate() {
		Fixture owner = persistOwner();
		TransactionResponse created = transactionService.createTransaction(owner.email(),
				request("25.50", TransactionType.EXPENSE, "Lunch", TX_DATE, owner.foodId()));
		LocalDateTime frozen = LocalDateTime.of(2020, 1, 1, 0, 0);
		jdbcTemplate.update("UPDATE transactions SET created_at = ?, updated_at = ? WHERE id = ?", frozen, frozen,
				created.id());

		TransactionResponse updated = transactionService.updateTransaction(owner.email(), created.id(),
				request("40.00", TransactionType.EXPENSE, "Dinner", LocalDate.of(2026, 12, 18), owner.travelId()));

		Map<String, Object> row = transactionRow(created.id());
		assertThat(updated.id()).isEqualTo(created.id());
		assertThat(updated.amount()).isEqualByComparingTo("40.00");
		assertThat(updated.description()).isEqualTo("Dinner");
		assertThat(updated.transactionDate()).isEqualTo(LocalDate.of(2026, 12, 18));
		assertThat(updated.categoryId()).isEqualTo(owner.travelId());
		assertThat(updated.categoryName()).isEqualTo("Travel");
		assertThat(row.get("amount")).isEqualTo(new BigDecimal("40.00"));
		assertThat(row.get("description")).isEqualTo("Dinner");
		assertThat(row.get("category_id")).isEqualTo(owner.travelId());
		assertThat(row.get("user_id")).isEqualTo(owner.userId());
		assertThat(toLocalDateTime(row.get("created_at"))).isEqualTo(frozen);
		assertThat(toLocalDateTime(row.get("updated_at"))).isAfter(frozen);
		assertThat(updated.createdAt()).isEqualTo(frozen);
	}

	@Test
	void mi32_validCategoryAndTypeReassignment() {
		Fixture owner = persistOwner();
		TransactionResponse created = create(owner, "25.50", TransactionType.EXPENSE, owner.foodId(), TX_DATE);

		TransactionResponse updated = transactionService.updateTransaction(owner.email(), created.id(),
				request("1000.00", TransactionType.INCOME, "Pay", TX_DATE, owner.salaryId()));

		assertThat(updated.type()).isEqualTo(TransactionType.INCOME);
		assertThat(updated.categoryId()).isEqualTo(owner.salaryId());
		assertThat(transactionRow(created.id()).get("type")).isEqualTo("INCOME");
		assertThat(transactionRow(created.id()).get("category_id")).isEqualTo(owner.salaryId());
		assertThat(transactionRepository.existsByCategoryId(owner.foodId())).isFalse();
		assertThat(transactionRepository.existsByCategoryId(owner.salaryId())).isTrue();
	}

	@Test
	void mi33_invalidAndForeignUpdatesPreserveData() {
		Fixture owner = persistOwner();
		Fixture other = persistOwner();
		TransactionResponse created = transactionService.createTransaction(owner.email(),
				request("25.50", TransactionType.EXPENSE, "Lunch", TX_DATE, owner.foodId()));
		TransactionResponse foreign = create(other, "18.00", TransactionType.EXPENSE, other.foodId(), TX_DATE);
		long missingTransactionId = unusedId("transactions");
		long missingCategoryId = unusedId("categories");

		assertThatThrownBy(() -> transactionService.updateTransaction(owner.email(), missingTransactionId,
				request("99.00", TransactionType.EXPENSE, "Changed", TX_DATE, owner.foodId())))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThatThrownBy(() -> transactionService.updateTransaction(owner.email(), foreign.id(),
				request("99.00", TransactionType.EXPENSE, "Changed", TX_DATE, owner.foodId())))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThatThrownBy(() -> transactionService.updateTransaction(owner.email(), created.id(),
				request("99.00", TransactionType.EXPENSE, "Changed", TX_DATE, missingCategoryId)))
				.isInstanceOf(CategoryNotFoundException.class);
		assertThatThrownBy(() -> transactionService.updateTransaction(owner.email(), created.id(),
				request("99.00", TransactionType.EXPENSE, "Changed", TX_DATE, other.foodId())))
				.isInstanceOf(CategoryNotFoundException.class);
		assertThatThrownBy(() -> transactionService.updateTransaction(owner.email(), created.id(),
				request("99.00", TransactionType.INCOME, "Changed", TX_DATE, owner.foodId())))
				.isInstanceOf(TransactionTypeMismatchException.class);

		Map<String, Object> unchanged = transactionRow(created.id());
		assertThat(unchanged.get("amount")).isEqualTo(new BigDecimal("25.50"));
		assertThat(unchanged.get("type")).isEqualTo("EXPENSE");
		assertThat(unchanged.get("description")).isEqualTo("Lunch");
		assertThat(unchanged.get("category_id")).isEqualTo(owner.foodId());
		assertThat(unchanged.get("user_id")).isEqualTo(owner.userId());
		assertThat(transactionRow(foreign.id()).get("amount")).isEqualTo(new BigDecimal("18.00"));
	}

	@Test
	void mi34_transactionDeletionAndOwnership() {
		Fixture owner = persistOwner();
		Fixture other = persistOwner();
		TransactionResponse created = create(owner, "16.00", TransactionType.EXPENSE, owner.foodId(), TX_DATE);
		long missingId = unusedId("transactions");

		assertThatThrownBy(() -> transactionService.deleteTransaction(other.email(), created.id()))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThatThrownBy(() -> transactionService.deleteTransaction(owner.email(), missingId))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThat(transactionRow(created.id()).get("amount")).isEqualTo(new BigDecimal("16.00"));

		transactionService.deleteTransaction(owner.email(), created.id());
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM transactions WHERE id = ?", Integer.class,
				created.id())).isZero();
		assertThat(userRepository.findByEmail(owner.email())).isPresent();
		assertThat(categoryRepository.findByIdAndUserId(owner.foodId(), owner.userId())).isPresent();
	}

	@Test
	void mi35_categoryReferenceRestrictions() {
		Fixture owner = persistOwner();
		TransactionResponse created = create(owner, "14.00", TransactionType.EXPENSE, owner.foodId(), TX_DATE);

		assertThatThrownBy(() -> categoryService.deleteCategory(owner.email(), owner.foodId()))
				.isInstanceOf(CategoryInUseException.class);
		assertThatThrownBy(() -> categoryService.updateCategory(owner.email(), owner.foodId(),
				new CategoryUpdateRequest("Food", TransactionType.INCOME, null)))
				.isInstanceOf(CategoryInUseException.class);

		CategoryResponse renamed = categoryService.updateCategory(owner.email(), owner.foodId(),
				new CategoryUpdateRequest("Groceries", TransactionType.EXPENSE, null));
		assertThat(renamed.name()).isEqualTo("Groceries");
		assertThat(transactionService.getTransaction(owner.email(), created.id()).categoryName()).isEqualTo("Groceries");

		transactionService.updateTransaction(owner.email(), created.id(),
				request("14.00", TransactionType.EXPENSE, null, TX_DATE, owner.travelId()));
		categoryService.deleteCategory(owner.email(), owner.foodId());
		assertThat(categoryRepository.findByIdAndUserId(owner.foodId(), owner.userId())).isEmpty();

		TransactionResponse remaining = create(owner, "15.00", TransactionType.EXPENSE, owner.travelId(), TX_DATE);
		transactionService.deleteTransaction(owner.email(), remaining.id());
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM transactions WHERE category_id = ?", Integer.class, owner.travelId()))
				.isEqualTo(1);
		assertThatThrownBy(() -> categoryService.updateCategory(owner.email(), owner.travelId(),
				new CategoryUpdateRequest("Travel", TransactionType.INCOME, null)))
				.isInstanceOf(CategoryInUseException.class);
		assertThatThrownBy(() -> categoryService.deleteCategory(owner.email(), owner.travelId()))
				.isInstanceOf(CategoryInUseException.class);

		transactionService.deleteTransaction(owner.email(), created.id());
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM transactions WHERE category_id = ?", Integer.class, owner.travelId()))
				.isZero();

		CategoryResponse retyped = categoryService.updateCategory(owner.email(), owner.travelId(),
				new CategoryUpdateRequest("Travel", TransactionType.INCOME, null));
		assertThat(retyped.type()).isEqualTo(TransactionType.INCOME);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT type FROM categories WHERE id = ?", String.class, owner.travelId()))
				.isEqualTo("INCOME");
		categoryService.deleteCategory(owner.email(), owner.travelId());
		assertThat(categoryRepository.findByIdAndUserId(owner.travelId(), owner.userId())).isEmpty();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM categories WHERE id = ?", Integer.class, owner.travelId()))
				.isZero();
	}

	/**
	 * MI36 uses a surrounding READ_COMMITTED transaction so the service update and
	 * delete join that outer transaction. This verifies participation in the
	 * surrounding transaction after SQL has been flushed. It does not prove an
	 * independent service commit boundary.
	 */
	@Test
	void mi36_realMysqlRollbackAfterFlushedUpdateAndDelete() {
		Fixture owner = persistOwner();
		TransactionResponse created = transactionService.createTransaction(owner.email(),
				request("25.50", TransactionType.EXPENSE, "Lunch", TX_DATE, owner.foodId()));
		TransactionTemplate outer = new TransactionTemplate(transactionManager);
		outer.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

		outer.executeWithoutResult(status -> {
			transactionService.updateTransaction(owner.email(), created.id(),
					request("99.00", TransactionType.EXPENSE, "Changed", LocalDate.of(2026, 12, 18), owner.travelId()));
			assertThat(jdbcAmount(created.id())).isEqualByComparingTo("99.00");
			assertThat(transactionRow(created.id()).get("category_id")).isEqualTo(owner.travelId());
			status.setRollbackOnly();
		});
		Map<String, Object> restored = transactionRow(created.id());
		assertThat(restored.get("amount")).isEqualTo(new BigDecimal("25.50"));
		assertThat(restored.get("description")).isEqualTo("Lunch");
		assertThat(restored.get("transaction_date")).isEqualTo(TX_DATE.toString());
		assertThat(restored.get("category_id")).isEqualTo(owner.foodId());

		outer.executeWithoutResult(status -> {
			transactionService.deleteTransaction(owner.email(), created.id());
			assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM transactions WHERE id = ?", Integer.class,
					created.id())).isZero();
			status.setRollbackOnly();
		});
		assertThat(transactionRow(created.id()).get("amount")).isEqualTo(new BigDecimal("25.50"));
		assertThat(categoryRepository.findByIdAndUserId(owner.foodId(), owner.userId())).isPresent();
	}

	private void requireApprovedDatabase() throws SQLException {
		try (Connection connection = dataSource.getConnection()) {
			String product = connection.getMetaData().getDatabaseProductName();
			String url = connection.getMetaData().getURL();
			if (product == null || !product.toLowerCase(Locale.ROOT).contains("mysql")) {
				throw new IllegalStateException("Transaction MySQL integration tests refuse a non-MySQL connection");
			}
			if (!APPROVED_DATABASE.equals(connection.getCatalog()) || url == null
					|| !url.startsWith(MySqlTransactionIntegrationSafetyInitializer.APPROVED_URL)) {
				throw new IllegalStateException(
						"Transaction MySQL integration tests refuse any database other than expense_tracker_transaction_it");
			}
		}
		String selected = jdbcTemplate.queryForObject("SELECT DATABASE()", String.class);
		if (!APPROVED_DATABASE.equals(selected)) {
			throw new IllegalStateException(
					"Transaction MySQL integration tests refuse any database other than expense_tracker_transaction_it");
		}
	}

	private Fixture persistOwner() {
		String email = EMAIL_PREFIX + UUID.randomUUID() + "@example.com";
		Long userId = transactionTemplate.execute(status -> userRepository.saveAndFlush(
				new User("Owner", email, passwordEncoder.encode(PASSWORD), Role.USER)).getId());
		fixtures.add(new Fixture(email, userId, null, null, null));
		CategoryResponse food = categoryService.createCategory(email,
				new CategoryCreateRequest("Food", TransactionType.EXPENSE, null));
		CategoryResponse travel = categoryService.createCategory(email,
				new CategoryCreateRequest("Travel", TransactionType.EXPENSE, null));
		CategoryResponse salary = categoryService.createCategory(email,
				new CategoryCreateRequest("Salary", TransactionType.INCOME, null));
		Fixture fixture = new Fixture(email, userId, food.id(), travel.id(), salary.id());
		fixtures.set(fixtures.size() - 1, fixture);
		return fixture;
	}

	private TransactionResponse create(Fixture owner, String amount, TransactionType type, Long categoryId,
			LocalDate date) {
		return transactionService.createTransaction(owner.email(), request(amount, type, null, date, categoryId));
	}

	private static TransactionRequest request(String amount, TransactionType type, String description, LocalDate date,
			Long categoryId) {
		return new TransactionRequest(new BigDecimal(amount), type, description, date, categoryId);
	}

	private static TransactionFilter filter(Integer page, TransactionType type, Long categoryId, LocalDate startDate,
			LocalDate endDate, String sortBy, String sortDirection) {
		return new TransactionFilter(page, null, type, categoryId, startDate, endDate, sortBy, sortDirection);
	}

	private List<Long> ids(String email, TransactionFilter filter) {
		return transactionService.getTransactions(email, filter).content().stream().map(TransactionResponse::id).toList();
	}

	private void assertRejectedAmount(Fixture owner, String amount) {
		assertThatThrownBy(() -> transactionService.createTransaction(owner.email(),
				request(amount, TransactionType.EXPENSE, "Lunch", TX_DATE, owner.foodId())))
				.isInstanceOf(InvalidTransactionRequestException.class);
	}

	private Map<String, Object> transactionRow(long id) {
		Map<String, Object> row = jdbcTemplate.queryForMap("""
				SELECT id, amount, type, description, transaction_date, user_id, category_id, created_at, updated_at
				FROM transactions WHERE id = ?
				""", id);
		Map<String, Object> normalized = new LinkedHashMap<>();
		normalized.put("id", longValue(row.get("id")));
		normalized.put("amount", new BigDecimal(row.get("amount").toString()));
		normalized.put("type", String.valueOf(row.get("type")));
		normalized.put("description", row.get("description"));
		normalized.put("transaction_date", row.get("transaction_date").toString());
		normalized.put("user_id", longValue(row.get("user_id")));
		normalized.put("category_id", longValue(row.get("category_id")));
		normalized.put("created_at", row.get("created_at"));
		normalized.put("updated_at", row.get("updated_at"));
		return normalized;
	}

	private BigDecimal jdbcAmount(long id) {
		return jdbcTemplate.query("SELECT amount FROM transactions WHERE id = ?", rs -> {
			assertThat(rs.next()).isTrue();
			return rs.getBigDecimal("amount");
		}, id);
	}

	private void setCreatedAt(long id, LocalDateTime createdAt) {
		jdbcTemplate.update("UPDATE transactions SET created_at = ? WHERE id = ?", createdAt, id);
	}

	private long unusedId(String table) {
		String sql = switch (table) {
			case "categories" -> "SELECT COALESCE(MAX(id), 0) + 100000 FROM categories";
			case "transactions" -> "SELECT COALESCE(MAX(id), 0) + 100000 FROM transactions";
			default -> throw new IllegalArgumentException("Unsupported unused-id table");
		};
		Long value = jdbcTemplate.queryForObject(sql, Long.class);
		return value == null ? 100000L : value;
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

	private Map<String, Map<String, Object>> columns(String table) {
		Map<String, Map<String, Object>> columns = new LinkedHashMap<>();
		jdbcTemplate.query("""
				SELECT COLUMN_NAME, IS_NULLABLE, DATA_TYPE, COLUMN_TYPE
				FROM information_schema.COLUMNS
				WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
				""", rs -> {
			Map<String, Object> meta = new LinkedHashMap<>();
			meta.put("nullable", rs.getString("IS_NULLABLE"));
			meta.put("dataType", rs.getString("DATA_TYPE").toLowerCase(Locale.ROOT));
			meta.put("columnType", rs.getString("COLUMN_TYPE"));
			columns.put(rs.getString("COLUMN_NAME").toLowerCase(Locale.ROOT), meta);
		}, table);
		return columns;
	}

	private static void assertTypeSupportsIncomeAndExpense(Map<String, Object> typeColumn) {
		assertThat(typeColumn).isNotNull();
		String dataType = String.valueOf(typeColumn.get("dataType"));
		String columnType = String.valueOf(typeColumn.get("columnType")).toUpperCase(Locale.ROOT);
		if ("enum".equals(dataType)) {
			assertThat(columnType).contains("INCOME").contains("EXPENSE");
			return;
		}
		assertThat(dataType).isIn("varchar", "char");
		assertThat(columnType).contains("CHAR");
	}

	private static LocalDateTime toLocalDateTime(Object value) {
		if (value instanceof LocalDateTime localDateTime) {
			return localDateTime;
		}
		if (value instanceof Timestamp timestamp) {
			return timestamp.toLocalDateTime();
		}
		throw new IllegalArgumentException("Unsupported timestamp value");
	}

	private static long longValue(Object value) {
		return ((Number) value).longValue();
	}

	private record Fixture(String email, Long userId, Long foodId, Long travelId, Long salaryId) {
	}

}
