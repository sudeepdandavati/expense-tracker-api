package com.expensetracker.mysql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.sql.DataSource;

import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.expensetracker.dto.request.CategoryCreateRequest;
import com.expensetracker.dto.request.CategoryUpdateRequest;
import com.expensetracker.dto.request.RegisterRequest;
import com.expensetracker.dto.response.CategoryResponse;
import com.expensetracker.dto.response.UserResponse;
import com.expensetracker.entity.Category;
import com.expensetracker.entity.Role;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;
import com.expensetracker.exception.CategoryInUseException;
import com.expensetracker.exception.CategoryNotFoundException;
import com.expensetracker.exception.DuplicateCategoryConstraintDetector;
import com.expensetracker.exception.DuplicateCategoryException;
import com.expensetracker.repository.CategoryRepository;
import com.expensetracker.repository.TransactionRepository;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.security.JwtService;
import com.expensetracker.service.AuthService;
import com.expensetracker.service.CategoryService;

import jakarta.persistence.LockModeType;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql-category-it")
@ContextConfiguration(initializers = MySqlCategoryIntegrationSafetyInitializer.class)
@EnabledIfEnvironmentVariable(named = "MYSQL_CATEGORY_IT", matches = "true")
class CategoryMySqlIntegrationTest {

	private static final String APPROVED_DATABASE = "expense_tracker_category_it";

	private static final String PASSWORD = "Password1!";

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

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private JwtService jwtService;

	private TransactionTemplate transactionTemplate;

	private final List<Fixture> fixtures = new ArrayList<>();

	@BeforeEach
	void setUp() throws SQLException {
		transactionTemplate = new TransactionTemplate(transactionManager);
		requireApprovedDatabase();
	}

	@AfterEach
	void deleteFixtures() throws SQLException {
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
	void verifiesMysqlProductCatalogCharsetCollationAndSchema() throws SQLException {
		try (Connection connection = dataSource.getConnection()) {
			assertThat(connection.getMetaData().getDatabaseProductName()).containsIgnoringCase("MySQL");
			assertThat(connection.getMetaData().getDatabaseProductVersion()).startsWith("8.");
			assertThat(connection.getCatalog()).isEqualTo(APPROVED_DATABASE);
			String url = connection.getMetaData().getURL();
			assertThat(url).startsWith(MySqlCategoryIntegrationSafetyInitializer.APPROVED_URL);
			assertThat(url).doesNotContain("?");
			assertThat(url).doesNotContain("@");
		}
		assertThat(jdbcTemplate.queryForObject("SELECT DATABASE()", String.class)).isEqualTo(APPROVED_DATABASE);

		Map<String, Object> schema = jdbcTemplate.queryForMap("""
				SELECT DEFAULT_CHARACTER_SET_NAME AS charset_name, DEFAULT_COLLATION_NAME AS collation_name
				FROM information_schema.SCHEMATA
				WHERE SCHEMA_NAME = DATABASE()
				""");
		assertThat(schema.get("charset_name")).isEqualTo("utf8mb4");
		assertThat(schema.get("collation_name")).isEqualTo("utf8mb4_unicode_ci");

		String users = table("users");
		String categories = table("categories");
		String transactions = table("transactions");
		assertThat(engine(users)).isEqualToIgnoringCase("InnoDB");
		assertThat(engine(categories)).isEqualToIgnoringCase("InnoDB");
		assertThat(engine(transactions)).isEqualToIgnoringCase("InnoDB");

		Map<String, Map<String, Object>> columns = columns(categories);
		assertThat(columns.keySet()).contains("id", "name", "type", "description", "user_id", "created_at", "updated_at");
		assertColumn(columns, "name", false, "varchar", 100L);
		assertColumn(columns, "description", true, "varchar", 255L);
		assertEnumColumn(columns, "type", false, Set.of("EXPENSE", "INCOME"));
		assertThat(columns.get("user_id").get("nullable")).isEqualTo("NO");
		assertThat(columns.get("created_at").get("nullable")).isEqualTo("NO");
		assertThat(columns.get("updated_at").get("nullable")).isEqualTo("NO");
		assertThat(columns.get("created_at").get("dataType")).isEqualTo("datetime");
		assertThat(columns.get("updated_at").get("dataType")).isEqualTo("datetime");
		assertThat(columns.get("name").get("collation")).isEqualTo("utf8mb4_unicode_ci");

		Map<String, List<String>> categoryIndexes = indexColumns(categories);
		assertThat(categoryIndexes.get("PRIMARY")).containsExactly("id");
		assertThat(categoryIndexes.get("uk_categories_user_name_type")).containsExactly("user_id", "name", "type");
		assertThat(categoryIndexes.get("idx_categories_user_id")).containsExactly("user_id");
		assertThat(categoryIndexes.get("idx_categories_user_id_type")).containsExactly("user_id", "type");
		assertThat(nonUnique(categories, "PRIMARY")).isZero();
		assertThat(nonUnique(categories, "uk_categories_user_name_type")).isZero();

		Map<String, List<String>> transactionIndexes = indexColumns(transactions);
		assertThat(transactionIndexes.get("idx_transactions_user_id")).containsExactly("user_id");
		assertThat(transactionIndexes.get("idx_transactions_category_id")).containsExactly("category_id");
		assertThat(transactionIndexes.get("idx_transactions_user_id_transaction_date"))
				.containsExactly("user_id", "transaction_date");
		assertThat(transactionIndexes.get("idx_transactions_user_id_type")).containsExactly("user_id", "type");

		List<String> foreignKeys = foreignKeys();
		assertThat(foreignKeys).anyMatch(value -> value.startsWith("categories.user_id->users.id "));
		assertThat(foreignKeys).anyMatch(value -> value.startsWith("transactions.category_id->categories.id "));
		assertThat(foreignKeys).anyMatch(value -> value.startsWith("transactions.user_id->users.id "));
	}

	@Test
	void persistsNormalizedCategoriesForTheAuthenticatedOwner() {
		String email = register("Owner");
		CategoryResponse expense = categoryService.createCategory(email,
				new CategoryCreateRequest("  Café  ", TransactionType.EXPENSE, "\u3000Weekly  shop\u00A0"));
		CategoryResponse income = categoryService.createCategory(email,
				new CategoryCreateRequest("Salary", TransactionType.INCOME, null));

		assertThat(expense.id()).isNotNull().isPositive();
		assertThat(income.id()).isNotNull().isNotEqualTo(expense.id());
		assertThat(expense.createdAt()).isNotNull();
		assertThat(expense.updatedAt()).isNotNull();
		assertThat(income.description()).isNull();

		Map<String, Object> expenseRow = categoryRow(expense.id());
		Map<String, Object> incomeRow = categoryRow(income.id());
		assertThat(expenseRow.get("name")).isEqualTo("Café");
		assertThat(expenseRow.get("description")).isEqualTo("Weekly  shop");
		assertThat(expenseRow.get("type")).isEqualTo("EXPENSE");
		assertThat(longValue(expenseRow.get("user_id"))).isEqualTo(userId(email));
		assertThat(incomeRow.get("name")).isEqualTo("Salary");
		assertThat(incomeRow.get("type")).isEqualTo("INCOME");
		assertThat(incomeRow.get("description")).isNull();
		assertThat(longValue(incomeRow.get("user_id"))).isEqualTo(userId(email));
		assertThat(timestamp(expenseRow.get("created_at"))).isNotNull();
		assertThat(timestamp(expenseRow.get("updated_at"))).isNotNull();
		assertThat(categoryCount(email)).isEqualTo(2);
	}

	@Test
	void rejectsDuplicatesWhileAllowingDifferentTypeAndOwner() {
		String email = register("Owner");
		String other = register("Other");
		categoryService.createCategory(email, new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null));

		for (String duplicate : List.of("Groceries", "GROCERIES", "groceries", "GrOcErIeS", "  Groceries  ",
				"\u00A0Groceries\u3000")) {
			assertThatThrownBy(() -> categoryService.createCategory(email,
					new CategoryCreateRequest(duplicate, TransactionType.EXPENSE, "other")))
					.isInstanceOf(DuplicateCategoryException.class)
					.hasMessage(DuplicateCategoryException.MESSAGE);
		}
		assertThat(categoryCount(email)).isEqualTo(1);

		CategoryResponse income = categoryService.createCategory(email,
				new CategoryCreateRequest("Groceries", TransactionType.INCOME, null));
		CategoryResponse foreign = categoryService.createCategory(other,
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null));
		assertThat(income.type()).isEqualTo(TransactionType.INCOME);
		assertThat(foreign.id()).isNotEqualTo(income.id());
		assertThat(categoryCount(email)).isEqualTo(2);
		assertThat(categoryCount(other)).isEqualTo(1);

		Throwable directConflict = catchThrowable(() -> transactionTemplate.executeWithoutResult(status -> {
			User owner = userRepository.findByEmail(email).orElseThrow();
			categoryRepository.saveAndFlush(new Category("Groceries", TransactionType.EXPENSE, owner));
		}));
		assertThat(integrity(directConflict)).isNotNull();
		assertThat(categoryCount(email)).isEqualTo(2);

		assertThatThrownBy(() -> categoryService.updateCategory(email, income.id(),
				new CategoryUpdateRequest("Groceries", TransactionType.EXPENSE, null)))
				.isInstanceOf(DuplicateCategoryException.class);
		Map<String, Object> unchanged = categoryRow(income.id());
		assertThat(unchanged.get("type")).isEqualTo("INCOME");

		CategoryResponse renamed = categoryService.updateCategory(email, income.id(),
				new CategoryUpdateRequest("Groceries", TransactionType.INCOME, "Kept"));
		assertThat(renamed.id()).isEqualTo(income.id());
		assertThat(categoryRow(income.id()).get("description")).isEqualTo("Kept");
	}

	@Test
	void distinguishesCollationEqualityFromJavaNormalization() {
		String nameCollation = jdbcTemplate.queryForObject("""
				SELECT COLLATION_NAME FROM information_schema.COLUMNS
				WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'categories' AND COLUMN_NAME = 'name'
				""", String.class);
		assertThat(nameCollation).isEqualTo("utf8mb4_unicode_ci");
		assertThat(collationEquals("Food", "food")).isEqualTo(1);
		assertThat(collationEquals("Cafe", "Café")).isEqualTo(1);
		assertThat(collationEquals("Food", "Food ")).isEqualTo(1);

		String email = register("Owner");
		CategoryResponse created = categoryService.createCategory(email,
				new CategoryCreateRequest("Cafe", TransactionType.EXPENSE, null));
		assertThat(categoryRow(created.id()).get("name")).isEqualTo("Cafe");

		assertThatThrownBy(() -> categoryService.createCategory(email,
				new CategoryCreateRequest("Café", TransactionType.EXPENSE, null)))
				.isInstanceOf(DuplicateCategoryException.class);
		assertThatThrownBy(() -> categoryService.createCategory(email,
				new CategoryCreateRequest("  Cafe  ", TransactionType.EXPENSE, null)))
				.isInstanceOf(DuplicateCategoryException.class);
		assertThat(categoryCount(email)).isEqualTo(1);

		Throwable paddedInsert = catchThrowable(() -> transactionTemplate.executeWithoutResult(status -> {
			User owner = userRepository.findByEmail(email).orElseThrow();
			categoryRepository.saveAndFlush(new Category("Cafe ", TransactionType.EXPENSE, owner));
		}));
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(paddedInsert)).isTrue();
		assertThat(categoryCount(email)).isEqualTo(1);
		assertThat(categoryRow(created.id()).get("name")).isEqualTo("Cafe");
	}

	@Test
	void identifiesTheRealCategoryUniqueConstraintAndIgnoresOtherIntegrityFailures() {
		String email = register("Owner");
		categoryService.createCategory(email, new CategoryCreateRequest("Food", TransactionType.EXPENSE, null));

		Throwable duplicate = catchThrowable(() -> transactionTemplate.executeWithoutResult(status -> {
			User owner = userRepository.findByEmail(email).orElseThrow();
			categoryRepository.saveAndFlush(new Category("Food", TransactionType.EXPENSE, owner));
		}));
		DataIntegrityViolationException duplicateViolation = integrity(duplicate);
		assertThat(duplicateViolation).isNotNull();
		SQLException duplicateSql = sqlException(duplicate);
		assertThat((Throwable) duplicateSql).isNotNull();
		assertThat(duplicateSql.getErrorCode()).isEqualTo(1062);
		assertThat(duplicateSql.getSQLState()).isEqualTo("23000");
		assertThat(constraintName(duplicate)).endsWith("uk_categories_user_name_type");
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(duplicate)).isTrue();
		assertThat(categoryCount(email)).isEqualTo(1);

		Throwable emailConflict = catchThrowable(() -> transactionTemplate.executeWithoutResult(status -> {
			userRepository.saveAndFlush(new User("Again", email, passwordEncoder.encode(PASSWORD)));
		}));
		SQLException emailSql = sqlException(emailConflict);
		assertThat((Throwable) emailSql).isNotNull();
		assertThat(emailSql.getErrorCode()).isEqualTo(1062);
		assertThat(emailSql.getSQLState()).isEqualTo("23000");
		assertThat(constraintName(emailConflict)).doesNotEndWith("uk_categories_user_name_type");
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(emailConflict)).isFalse();
		assertThat(userRepository.findByEmail(email)).isPresent();
	}

	@Test
	void listsFiltersAndRetrievesOnlyOwnedCategories() {
		String email = register("Owner");
		String other = register("Other");
		String admin = registerAdmin();
		CategoryResponse alpha = categoryService.createCategory(email,
				new CategoryCreateRequest("Alpha", TransactionType.EXPENSE, null));
		CategoryResponse sameExpense = categoryService.createCategory(email,
				new CategoryCreateRequest("Same", TransactionType.EXPENSE, null));
		CategoryResponse bravo = categoryService.createCategory(email,
				new CategoryCreateRequest("Bravo", TransactionType.INCOME, null));
		CategoryResponse sameIncome = categoryService.createCategory(email,
				new CategoryCreateRequest("Same", TransactionType.INCOME, null));
		CategoryResponse zulu = categoryService.createCategory(email,
				new CategoryCreateRequest("Zulu", TransactionType.EXPENSE, null));
		categoryService.createCategory(other, new CategoryCreateRequest("Foreign", TransactionType.EXPENSE, null));
		categoryService.createCategory(admin, new CategoryCreateRequest("AdminOnly", TransactionType.EXPENSE, null));

		assertThat(categoryService.getCategories(register("Empty"), null)).isEmpty();
		assertThat(categoryService.getCategories(email, null)).extracting(CategoryResponse::name)
				.containsExactly("Alpha", "Bravo", "Same", "Same", "Zulu");
		assertThat(categoryService.getCategories(email, null)).extracting(CategoryResponse::id)
				.containsExactly(alpha.id(), bravo.id(), sameExpense.id(), sameIncome.id(), zulu.id());
		assertThat(categoryService.getCategories(email, TransactionType.INCOME)).extracting(CategoryResponse::id)
				.containsExactly(bravo.id(), sameIncome.id());
		assertThat(categoryService.getCategories(email, TransactionType.EXPENSE)).extracting(CategoryResponse::name)
				.containsExactly("Alpha", "Same", "Zulu");
		assertThat(categoryService.getCategories(admin, null)).extracting(CategoryResponse::name)
				.containsExactly("AdminOnly");

		List<String> collationOrder = jdbcTemplate.query("""
				SELECT sample_name FROM (
					SELECT 'Alpha' AS sample_name
					UNION ALL SELECT 'bravo'
					UNION ALL SELECT 'Zulu'
				) samples
				ORDER BY sample_name COLLATE utf8mb4_unicode_ci
				""", (rs, row) -> rs.getString(1));
		assertThat(collationOrder).containsExactly("Alpha", "bravo", "Zulu");

		assertThat(categoryService.getCategoryById(email, alpha.id()).name()).isEqualTo("Alpha");
		assertThatThrownBy(() -> categoryService.getCategoryById(email, 9_000_000_000L))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);
		assertThatThrownBy(() -> categoryService.getCategoryById(other, alpha.id()))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);
		assertThatThrownBy(() -> categoryService.getCategoryById(admin, alpha.id()))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);
	}

	@Test
	void updatesPersistReplacementAndLeaveRejectedRowsUnchanged() {
		String email = register("Owner");
		String other = register("Other");
		CategoryResponse created = categoryService.createCategory(email,
				new CategoryCreateRequest("groceries", TransactionType.EXPENSE, "Old"));
		Map<String, Object> before = categoryRow(created.id());
		LocalDateTime createdAt = timestamp(before.get("created_at"));

		CategoryResponse unchanged = categoryService.updateCategory(email, created.id(),
				new CategoryUpdateRequest("groceries", TransactionType.EXPENSE, "Old"));
		assertThat(unchanged.id()).isEqualTo(created.id());
		assertThat(timestamp(categoryRow(created.id()).get("updated_at"))).isNotNull();

		CategoryResponse replaced = categoryService.updateCategory(email, created.id(),
				new CategoryUpdateRequest("  Market  ", TransactionType.EXPENSE, null));
		Map<String, Object> after = categoryRow(created.id());
		assertThat(after.get("name")).isEqualTo("Market");
		assertThat(after.get("description")).isNull();
		assertThat(longValue(after.get("id"))).isEqualTo(created.id());
		assertThat(longValue(after.get("user_id"))).isEqualTo(userId(email));
		assertThat(floor(timestamp(after.get("created_at")), datetimePrecision("created_at")))
				.isEqualTo(floor(createdAt, datetimePrecision("created_at")));
		assertThat(timestamp(after.get("updated_at"))).isNotNull();

		CategoryResponse cased = categoryService.updateCategory(email, created.id(),
				new CategoryUpdateRequest("MARKET", TransactionType.EXPENSE, "Desk"));
		assertThat(categoryRow(cased.id()).get("name")).isEqualTo("MARKET");

		CategoryResponse spare = categoryService.createCategory(email,
				new CategoryCreateRequest("Spare", TransactionType.EXPENSE, null));
		assertThat(categoryService.updateCategory(email, spare.id(),
				new CategoryUpdateRequest("Spare", TransactionType.INCOME, null)).type())
				.isEqualTo(TransactionType.INCOME);
		assertThat(categoryRow(spare.id()).get("type")).isEqualTo("INCOME");

		assertThatThrownBy(() -> categoryService.updateCategory(email, spare.id(),
				new CategoryUpdateRequest("MARKET", TransactionType.EXPENSE, null)))
				.isInstanceOf(DuplicateCategoryException.class);
		assertThat(categoryRow(spare.id()).get("type")).isEqualTo("INCOME");
		assertThat(categoryRow(spare.id()).get("name")).isEqualTo("Spare");

		assertThatThrownBy(() -> categoryService.updateCategory(other, created.id(),
				new CategoryUpdateRequest("Stolen", TransactionType.EXPENSE, null)))
				.isInstanceOf(CategoryNotFoundException.class);
		assertThatThrownBy(() -> categoryService.updateCategory(email, 9_000_000_000L,
				new CategoryUpdateRequest("Missing", TransactionType.EXPENSE, null)))
				.isInstanceOf(CategoryNotFoundException.class);
		assertThat(categoryRow(created.id()).get("name")).isEqualTo("MARKET");
	}

	@Test
	void protectsReferencedCategoriesAndDeletesUnusedOnes() {
		String email = register("Owner");
		String other = register("Other");
		CategoryResponse referenced = categoryService.createCategory(email,
				new CategoryCreateRequest("Rent", TransactionType.EXPENSE, "Home"));
		CategoryResponse keep = categoryService.createCategory(email,
				new CategoryCreateRequest("Keep", TransactionType.INCOME, null));
		CategoryResponse foreign = categoryService.createCategory(other,
				new CategoryCreateRequest("Foreign", TransactionType.EXPENSE, null));
		long transactionId = persistTransaction(email, referenced.id());
		Map<String, Object> transactionBefore = transactionRow(transactionId);

		CategoryResponse renamed = categoryService.updateCategory(email, referenced.id(),
				new CategoryUpdateRequest("Rent", TransactionType.EXPENSE, "Updated"));
		assertThat(renamed.description()).isEqualTo("Updated");
		assertThat(categoryRow(referenced.id()).get("description")).isEqualTo("Updated");
		assertThat(transactionRow(transactionId)).isEqualTo(transactionBefore);

		assertThatThrownBy(() -> categoryService.updateCategory(email, referenced.id(),
				new CategoryUpdateRequest("Rent", TransactionType.INCOME, "Updated")))
				.isInstanceOf(CategoryInUseException.class)
				.hasMessage(CategoryInUseException.TYPE_CHANGE_MESSAGE)
				.extracting(exception -> ((CategoryInUseException) exception).reason())
				.isEqualTo(CategoryInUseException.Reason.TYPE_CHANGE);
		assertThat(categoryRow(referenced.id()).get("type")).isEqualTo("EXPENSE");

		assertThatThrownBy(() -> categoryService.deleteCategory(email, referenced.id()))
				.isInstanceOf(CategoryInUseException.class)
				.hasMessage(CategoryInUseException.DELETE_MESSAGE)
				.extracting(exception -> ((CategoryInUseException) exception).reason())
				.isEqualTo(CategoryInUseException.Reason.DELETE);
		assertThat(categoryRow(referenced.id()).get("name")).isEqualTo("Rent");
		assertThat(transactionRow(transactionId)).isEqualTo(transactionBefore);

		categoryService.deleteCategory(email, keep.id());
		assertThat(categoryExists(keep.id())).isFalse();
		assertThatThrownBy(() -> categoryService.getCategoryById(email, keep.id()))
				.isInstanceOf(CategoryNotFoundException.class);
		assertThatThrownBy(() -> categoryService.deleteCategory(email, keep.id()))
				.isInstanceOf(CategoryNotFoundException.class);
		assertThatThrownBy(() -> categoryService.deleteCategory(email, foreign.id()))
				.isInstanceOf(CategoryNotFoundException.class);
		assertThatThrownBy(() -> categoryService.deleteCategory(email, 9_000_000_000L))
				.isInstanceOf(CategoryNotFoundException.class);
		assertThat(categoryRow(foreign.id()).get("name")).isEqualTo("Foreign");
		assertThat(categoryRow(referenced.id()).get("name")).isEqualTo("Rent");
		assertThat(userRepository.findByEmail(email)).isPresent();
		assertThat(userRepository.findByEmail(other)).isPresent();
	}

	@Test
	void directDeleteOfReferencedCategoryRollsBackOnTheForeignKey() {
		String email = register("Owner");
		CategoryResponse category = categoryService.createCategory(email,
				new CategoryCreateRequest("Bound", TransactionType.EXPENSE, null));
		long transactionId = persistTransaction(email, category.id());

		Throwable failure = catchThrowable(() -> transactionTemplate.executeWithoutResult(status -> {
			Category managed = categoryRepository.findById(category.id()).orElseThrow();
			categoryRepository.delete(managed);
			categoryRepository.flush();
		}));
		DataIntegrityViolationException violation = integrity(failure);
		assertThat(violation).isNotNull();
		SQLException sqlException = sqlException(failure);
		assertThat((Throwable) sqlException).isNotNull();
		assertThat(sqlException.getSQLState()).isEqualTo("23000");
		assertThat(sqlException.getErrorCode()).isIn(1451, 1452);
		ConstraintViolationException hibernateViolation = hibernateViolation(failure);
		assertThat(hibernateViolation).isNotNull();
		assertThat(hibernateViolation.getKind()).isEqualTo(ConstraintKind.FOREIGN_KEY);
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(failure)).isFalse();
		assertThat(categoryExists(category.id())).isTrue();
		assertThat(transactionRow(transactionId).get("category_id")).isNotNull();
		assertThat(foreignKeys()).anyMatch(value -> value.startsWith("transactions.category_id->categories.id "));
	}

	@Test
	void httpApiPersistsThroughTheSecurityFilterChain() throws Exception {
		String email = register("Http");
		String other = register("Other");
		String token = login(email);
		String otherToken = login(other);

		MvcResult created = json(token, post("/api/categories")
				.content(objectMapper.writeValueAsString(Map.of("name", "Groceries", "type", "EXPENSE"))))
				.andExpect(status().isCreated())
				.andExpect(header().string(HttpHeaders.LOCATION, org.hamcrest.Matchers.startsWith("/api/categories/")))
				.andReturn();
		long id = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();
		assertThat(created.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo("/api/categories/" + id);
		assertThat(longValue(categoryRow(id).get("user_id"))).isEqualTo(userId(email));

		json(token, get("/api/categories"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].name").value("Groceries"));
		json(token, get("/api/categories/" + id))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Groceries"));
		json(token, put("/api/categories/" + id)
				.content(objectMapper.writeValueAsString(Map.of("name", "Market", "type", "EXPENSE", "description", "Desk"))))
				.andExpect(status().isOk());
		assertThat(categoryRow(id).get("name")).isEqualTo("Market");

		json(token, post("/api/categories")
				.content(objectMapper.writeValueAsString(Map.of("name", "market", "type", "EXPENSE"))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(DuplicateCategoryException.MESSAGE));
		assertThat(categoryCount(email)).isEqualTo(1);

		json(otherToken, get("/api/categories/" + id))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value(CategoryNotFoundException.MESSAGE));

		long transactionId = persistTransaction(email, id);
		Map<String, Object> transactionBefore = transactionRow(transactionId);
		json(token, put("/api/categories/" + id)
				.content(objectMapper.writeValueAsString(Map.of("name", "Market", "type", "INCOME"))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(CategoryInUseException.TYPE_CHANGE_MESSAGE));
		json(token, delete("/api/categories/" + id))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(CategoryInUseException.DELETE_MESSAGE));
		assertThat(categoryRow(id).get("type")).isEqualTo("EXPENSE");
		assertThat(transactionRow(transactionId)).isEqualTo(transactionBefore);

		int beforeUnauthorized = categoryCount(email);
		mockMvc.perform(post("/api/categories").contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("name", "Hacked", "type", "EXPENSE"))))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.message").value("Authentication is required"));
		mockMvc.perform(put("/api/categories/" + id).contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt")
				.content(objectMapper.writeValueAsString(Map.of("name", "Hacked", "type", "INCOME"))))
				.andExpect(status().isUnauthorized());
		json(token, post("/api/categories").content("{\"type\":\"EXPENSE\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors").isArray());
		assertThat(categoryCount(email)).isEqualTo(beforeUnauthorized);
		assertThat(categoryRow(id).get("name")).isEqualTo("Market");

		long spare = categoryService.createCategory(email,
				new CategoryCreateRequest("Spare", TransactionType.INCOME, null)).id();
		String body = json(token, delete("/api/categories/" + spare))
				.andExpect(status().isNoContent())
				.andReturn()
				.getResponse()
				.getContentAsString();
		assertThat(body).isEmpty();
		assertThat(categoryExists(spare)).isFalse();
		json(token, get("/api/categories/" + spare)).andExpect(status().isNotFound());
	}

	@Test
	void serviceTransactionsDeclareReadCommittedAndOwnerFirstLocking() throws NoSuchMethodException {
		assertThat(isolation("createCategory", String.class, CategoryCreateRequest.class))
				.isEqualTo(Isolation.READ_COMMITTED);
		assertThat(isolation("updateCategory", String.class, Long.class, CategoryUpdateRequest.class))
				.isEqualTo(Isolation.READ_COMMITTED);
		assertThat(isolation("deleteCategory", String.class, Long.class)).isEqualTo(Isolation.READ_COMMITTED);
		Transactional read = AnnotationUtils.findAnnotation(
				CategoryService.class.getMethod("getCategories", String.class, TransactionType.class),
				Transactional.class);
		assertThat(read).isNotNull();
		assertThat(read.readOnly()).isTrue();

		Lock userLock = AnnotationUtils.findAnnotation(
				UserRepository.class.getMethod("findByEmailForUpdate", String.class), Lock.class);
		Lock categoryLock = AnnotationUtils.findAnnotation(
				CategoryRepository.class.getMethod("findOwnedByIdForUpdate", Long.class, Long.class), Lock.class);
		assertThat(userLock).isNotNull();
		assertThat(categoryLock).isNotNull();
		assertThat(userLock.value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
		assertThat(categoryLock.value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);

		String sessionIsolation = jdbcTemplate.queryForObject("SELECT @@transaction_isolation", String.class);
		assertThat(sessionIsolation).isNotBlank();
		TransactionTemplate readCommitted = new TransactionTemplate(transactionManager);
		readCommitted.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
		String applied = readCommitted.execute(
				status -> jdbcTemplate.queryForObject("SELECT @@transaction_isolation", String.class));
		assertThat(applied).isEqualTo("READ-COMMITTED");
	}

	private Isolation isolation(String method, Class<?>... parameters) throws NoSuchMethodException {
		Transactional transactional = AnnotationUtils.findAnnotation(
				CategoryService.class.getMethod(method, parameters), Transactional.class);
		assertThat(transactional).isNotNull();
		return transactional.isolation();
	}

	private String register(String name) {
		String email = "mysql-category-it-" + UUID.randomUUID() + "@example.com";
		UserResponse response = authService.register(new RegisterRequest(name, email, PASSWORD));
		fixtures.add(new Fixture(email, response.id()));
		return email;
	}

	private String registerAdmin() {
		String email = "mysql-category-it-" + UUID.randomUUID() + "@example.com";
		User admin = userRepository.saveAndFlush(
				new User("Admin", email, passwordEncoder.encode(PASSWORD), Role.ADMIN));
		fixtures.add(new Fixture(email, admin.getId()));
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

	private org.springframework.test.web.servlet.ResultActions json(String token,
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder) throws Exception {
		return mockMvc.perform(builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON));
	}

	private long persistTransaction(String email, long categoryId) {
		Long id = transactionTemplate.execute(status -> {
			User owner = userRepository.findByEmail(email).orElseThrow();
			Category category = categoryRepository.findByIdAndUserId(categoryId, owner.getId()).orElseThrow();
			Transaction transaction = new Transaction(new BigDecimal("19.40"), TransactionType.EXPENSE,
					LocalDate.of(2026, 12, 16), owner, category);
			transaction.setDescription("Train");
			return transactionRepository.saveAndFlush(transaction).getId();
		});
		return id;
	}

	private void requireApprovedDatabase() throws SQLException {
		try (Connection connection = dataSource.getConnection()) {
			String url = connection.getMetaData().getURL();
			if (!"MySQL".equalsIgnoreCase(connection.getMetaData().getDatabaseProductName())
					&& !connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT).contains("mysql")) {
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

	private Map<String, Object> categoryRow(long id) {
		return jdbcTemplate.queryForMap("""
				SELECT id, name, type, description, user_id, created_at, updated_at
				FROM categories WHERE id = ?
				""", id);
	}

	private Map<String, Object> transactionRow(long id) {
		Map<String, Object> row = jdbcTemplate.queryForMap("""
				SELECT id, amount, type, description, transaction_date, user_id, category_id
				FROM transactions WHERE id = ?
				""", id);
		Map<String, Object> normalized = new LinkedHashMap<>();
		normalized.put("id", longValue(row.get("id")));
		normalized.put("amount", new BigDecimal(row.get("amount").toString()));
		normalized.put("type", row.get("type"));
		normalized.put("description", row.get("description"));
		normalized.put("transaction_date", row.get("transaction_date").toString());
		normalized.put("user_id", longValue(row.get("user_id")));
		normalized.put("category_id", longValue(row.get("category_id")));
		return normalized;
	}

	private boolean categoryExists(long id) {
		Integer count = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM categories WHERE id = ?", Integer.class, id);
		return count != null && count > 0;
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
		Integer count = jdbcTemplate.queryForObject(sql, Integer.class, userId);
		return count == null ? 0 : count;
	}

	private long userId(String email) {
		return userRepository.findByEmail(email).orElseThrow().getId();
	}

	private int collationEquals(String left, String right) {
		Number result = jdbcTemplate.queryForObject(
				"SELECT (? COLLATE utf8mb4_unicode_ci) = (? COLLATE utf8mb4_unicode_ci)",
				Number.class, left, right);
		return result.intValue();
	}

	private int datetimePrecision(String column) {
		Number precision = jdbcTemplate.queryForObject("""
				SELECT DATETIME_PRECISION FROM information_schema.COLUMNS
				WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'categories' AND COLUMN_NAME = ?
				""", Number.class, column);
		return precision.intValue();
	}

	private String table(String expected) {
		String actual = jdbcTemplate.queryForObject("""
				SELECT TABLE_NAME FROM information_schema.TABLES
				WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = ?
				""", String.class, expected);
		assertThat(actual).isNotNull();
		return actual;
	}

	private String engine(String table) {
		return jdbcTemplate.queryForObject("""
				SELECT ENGINE FROM information_schema.TABLES
				WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
				""", String.class, table);
	}

	private Map<String, Map<String, Object>> columns(String table) {
		Map<String, Map<String, Object>> columns = new LinkedHashMap<>();
		jdbcTemplate.query("""
				SELECT COLUMN_NAME, IS_NULLABLE, CHARACTER_MAXIMUM_LENGTH, DATA_TYPE, COLUMN_TYPE,
						COLLATION_NAME, DATETIME_PRECISION
				FROM information_schema.COLUMNS
				WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
				""", rs -> {
			Map<String, Object> meta = new LinkedHashMap<>();
			meta.put("nullable", rs.getString("IS_NULLABLE"));
			meta.put("length", rs.getObject("CHARACTER_MAXIMUM_LENGTH"));
			meta.put("dataType", rs.getString("DATA_TYPE"));
			meta.put("columnType", rs.getString("COLUMN_TYPE"));
			meta.put("collation", rs.getString("COLLATION_NAME"));
			meta.put("precision", rs.getObject("DATETIME_PRECISION"));
			columns.put(rs.getString("COLUMN_NAME").toLowerCase(Locale.ROOT), meta);
		}, table);
		return columns;
	}

	private Map<String, List<String>> indexColumns(String table) {
		Map<String, List<String>> indexes = new LinkedHashMap<>();
		jdbcTemplate.query("""
				SELECT INDEX_NAME, COLUMN_NAME
				FROM information_schema.STATISTICS
				WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
				ORDER BY INDEX_NAME, SEQ_IN_INDEX
				""", rs -> {
			indexes.computeIfAbsent(rs.getString("INDEX_NAME"), key -> new ArrayList<>())
					.add(rs.getString("COLUMN_NAME"));
		}, table);
		return indexes;
	}

	private int nonUnique(String table, String index) {
		Number nonUnique = jdbcTemplate.queryForObject("""
				SELECT NON_UNIQUE FROM information_schema.STATISTICS
				WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND INDEX_NAME = ? AND SEQ_IN_INDEX = 1
				""", Number.class, table, index);
		return nonUnique.intValue();
	}

	private List<String> foreignKeys() {
		return jdbcTemplate.query("""
				SELECT TABLE_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME, REFERENCED_COLUMN_NAME, CONSTRAINT_NAME
				FROM information_schema.KEY_COLUMN_USAGE
				WHERE TABLE_SCHEMA = DATABASE() AND REFERENCED_TABLE_NAME IS NOT NULL
				""", (rs, row) -> rs.getString("TABLE_NAME").toLowerCase(Locale.ROOT) + "."
				+ rs.getString("COLUMN_NAME").toLowerCase(Locale.ROOT) + "->"
				+ rs.getString("REFERENCED_TABLE_NAME").toLowerCase(Locale.ROOT) + "."
				+ rs.getString("REFERENCED_COLUMN_NAME").toLowerCase(Locale.ROOT) + " ["
				+ rs.getString("CONSTRAINT_NAME") + "]");
	}

	private static void assertColumn(Map<String, Map<String, Object>> columns, String name, boolean nullable,
			String dataType, long length) {
		Map<String, Object> column = columns.get(name);
		assertThat(column).isNotNull();
		assertThat(column.get("nullable")).isEqualTo(nullable ? "YES" : "NO");
		assertThat(column.get("dataType")).isEqualTo(dataType);
		assertThat(((Number) column.get("length")).longValue()).isEqualTo(length);
	}

	private static void assertEnumColumn(Map<String, Map<String, Object>> columns, String name, boolean nullable,
			Set<String> members) {
		Map<String, Object> column = columns.get(name);
		assertThat(column).isNotNull();
		assertThat(column.get("nullable")).isEqualTo(nullable ? "YES" : "NO");
		assertThat(column.get("dataType")).isEqualTo("enum");
		List<String> actual = enumMembers(String.valueOf(column.get("columnType")));
		assertThat(actual).doesNotHaveDuplicates();
		assertThat(actual).containsExactlyInAnyOrderElementsOf(members);
	}

	private static List<String> enumMembers(String columnType) {
		assertThat(columnType).startsWith("enum(").endsWith(")");
		String body = columnType.substring("enum(".length(), columnType.length() - 1);
		List<String> members = new ArrayList<>();
		int index = 0;
		while (index < body.length()) {
			assertThat(body.charAt(index)).isEqualTo('\'');
			StringBuilder member = new StringBuilder();
			int cursor = index + 1;
			boolean closed = false;
			while (cursor < body.length()) {
				char current = body.charAt(cursor);
				if (current == '\'') {
					if (cursor + 1 < body.length() && body.charAt(cursor + 1) == '\'') {
						member.append('\'');
						cursor += 2;
						continue;
					}
					closed = true;
					cursor++;
					break;
				}
				member.append(current);
				cursor++;
			}
			assertThat(closed).isTrue();
			members.add(member.toString());
			if (cursor == body.length()) {
				index = cursor;
				break;
			}
			assertThat(body.charAt(cursor)).isEqualTo(',');
			index = cursor + 1;
		}
		assertThat(index).isEqualTo(body.length());
		assertThat(members).isNotEmpty();
		return members;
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

	private static DataIntegrityViolationException integrity(Throwable throwable) {
		Throwable current = throwable;
		while (current != null) {
			if (current instanceof DataIntegrityViolationException violation) {
				return violation;
			}
			current = current.getCause();
		}
		return null;
	}

	private static SQLException sqlException(Throwable throwable) {
		SQLException found = null;
		Throwable current = throwable;
		while (current != null) {
			if (current instanceof SQLException sqlException) {
				if (sqlException.getErrorCode() != 0) {
					return sqlException;
				}
				found = sqlException;
			}
			current = current.getCause();
		}
		return found;
	}

	private static String constraintName(Throwable throwable) {
		Throwable current = throwable;
		while (current != null) {
			if (current instanceof ConstraintViolationException violation && violation.getConstraintName() != null) {
				return violation.getConstraintName();
			}
			current = current.getCause();
		}
		return "";
	}

	private static ConstraintViolationException hibernateViolation(Throwable throwable) {
		Throwable current = throwable;
		while (current != null) {
			if (current instanceof ConstraintViolationException violation) {
				return violation;
			}
			current = current.getCause();
		}
		return null;
	}

	private record Fixture(String email, Long userId) {
	}

}
