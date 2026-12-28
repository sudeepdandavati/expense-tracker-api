package com.expensetracker.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionAttribute;
import org.springframework.transaction.interceptor.TransactionAttributeSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.dto.request.CategoryCreateRequest;
import com.expensetracker.dto.request.CategoryUpdateRequest;
import com.expensetracker.dto.request.TransactionRequest;
import com.expensetracker.dto.response.CategoryResponse;
import com.expensetracker.dto.response.TransactionPageResponse;
import com.expensetracker.dto.response.TransactionResponse;
import com.expensetracker.entity.Role;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;
import com.expensetracker.exception.CategoryInUseException;
import com.expensetracker.exception.CategoryNotFoundException;
import com.expensetracker.exception.TransactionNotFoundException;
import com.expensetracker.exception.TransactionTypeMismatchException;
import com.expensetracker.repository.CategoryRepository;
import com.expensetracker.repository.TransactionRepository;
import com.expensetracker.repository.UserRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class TransactionServiceIntegrationTest {

	private static final String FIXTURE_PASSWORD = "secret";

	@Autowired
	private TransactionService transactionService;

	@Autowired
	private CategoryService categoryService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CategoryRepository categoryRepository;

	@MockitoSpyBean
	private TransactionRepository transactionRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	@Autowired
	private EntityManager entityManager;

	private TransactionTemplate transactionTemplate;

	private final List<String> emails = new ArrayList<>();

	@BeforeEach
	void setUp() {
		transactionTemplate = new TransactionTemplate(transactionManager);
	}

	@AfterEach
	void deleteFixtures() {
		reset(transactionRepository);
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
	void i01ThroughI10_createPersistsOwnedIncomeAndExpenseWithGeneratedValues() {
		Fixture owner = persistOwner();
		assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

		TransactionResponse expense = transactionService.createTransaction(owner.email(),
				request("25.50", TransactionType.EXPENSE, "  Lunch  ", LocalDate.of(2026, 12, 16), owner.foodId()));
		TransactionResponse income = transactionService.createTransaction(owner.email(),
				request("1000.00", TransactionType.INCOME, null, LocalDate.of(2026, 12, 17), owner.salaryId()));
		TransactionResponse duplicate = transactionService.createTransaction(owner.email(),
				request("25.50", TransactionType.EXPENSE, "  Lunch  ", LocalDate.of(2026, 12, 16), owner.foodId()));

		Transaction persistedExpense = reload(expense.id());
		Transaction persistedIncome = reload(income.id());

		assertThat(expense.id()).isNotNull().isEqualTo(persistedExpense.getId());
		assertThat(duplicate.id()).isNotEqualTo(expense.id());
		assertThat(persistedExpense.getAmount()).isEqualByComparingTo("25.50");
		assertThat(persistedExpense.getUser().getId()).isEqualTo(owner.userId());
		assertThat(persistedExpense.getCategory().getId()).isEqualTo(owner.foodId());
		assertThat(persistedExpense.getType()).isEqualTo(TransactionType.EXPENSE);
		assertThat(persistedExpense.getDescription()).isEqualTo("Lunch");
		assertThat(persistedExpense.getCreatedAt()).isNotNull();
		assertThat(persistedExpense.getUpdatedAt()).isNotNull();
		assertThat(expense.createdAt()).isEqualTo(persistedExpense.getCreatedAt());
		assertThat(persistedIncome.getType()).isEqualTo(TransactionType.INCOME);
		assertThat(persistedIncome.getDescription()).isNull();
		assertThat(transactionsOf(owner.email())).hasSize(3);
	}

	@Test
	void i11ThroughI14_rejectedCreatesLeaveNoTransactionRow() {
		Fixture owner = persistOwner();
		Fixture other = persistOwner();

		assertThatThrownBy(() -> transactionService.createTransaction(owner.email(),
				request("10.00", TransactionType.EXPENSE, null, LocalDate.of(2026, 12, 16), other.foodId())))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage("Category not found");
		assertThatThrownBy(() -> transactionService.createTransaction(owner.email(),
				request("10.00", TransactionType.EXPENSE, null, LocalDate.of(2026, 12, 16), 9_000_000_000L)))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage("Category not found");
		assertThatThrownBy(() -> transactionService.createTransaction(owner.email(),
				request("10.00", TransactionType.INCOME, null, LocalDate.of(2026, 12, 16), owner.foodId())))
				.isInstanceOf(TransactionTypeMismatchException.class);

		assertThat(transactionsOf(owner.email())).isEmpty();
	}

	@Test
	void i15ThroughI17_retrieveOwnedTransactionAndHideForeignOrMissingRows() {
		Fixture owner = persistOwner();
		Fixture other = persistOwner();
		TransactionResponse created = transactionService.createTransaction(owner.email(),
				request("12.00", TransactionType.EXPENSE, "Taxi", LocalDate.of(2026, 12, 16), owner.foodId()));
		TransactionResponse foreign = transactionService.createTransaction(other.email(),
				request("18.00", TransactionType.EXPENSE, "Bus", LocalDate.of(2026, 12, 16), other.foodId()));

		TransactionResponse retrieved = transactionService.getTransaction(owner.email(), created.id());
		assertThat(retrieved.id()).isEqualTo(created.id());
		assertThat(retrieved.categoryName()).isEqualTo("Food");
		assertThatThrownBy(() -> transactionService.getTransaction(owner.email(), foreign.id()))
				.isInstanceOf(TransactionNotFoundException.class)
				.hasMessage("Transaction not found");
		assertThatThrownBy(() -> transactionService.getTransaction(owner.email(), 9_000_000_000L))
				.isInstanceOf(TransactionNotFoundException.class);
	}

	@Test
	void i18ThroughI32_listFilterSortAndPaginateOnlyOwnedRows() {
		Fixture owner = persistOwner();
		Fixture other = persistOwner();
		Fixture empty = persistOwner();
		TransactionResponse foodEarly = create(owner, "10.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 10));
		TransactionResponse foodLate = create(owner, "40.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 16));
		TransactionResponse travel = create(owner, "40.00", TransactionType.EXPENSE, owner.travelId(),
				LocalDate.of(2026, 12, 16));
		TransactionResponse salary = create(owner, "1000.00", TransactionType.INCOME, owner.salaryId(),
				LocalDate.of(2026, 12, 12));
		create(other, "99.00", TransactionType.EXPENSE, other.foodId(), LocalDate.of(2026, 12, 16));
		setCreatedAt(foodEarly.id(), LocalDateTime.of(2026, 12, 10, 8, 0, 0));
		setCreatedAt(foodLate.id(), LocalDateTime.of(2026, 12, 16, 8, 0, 0));
		setCreatedAt(travel.id(), LocalDateTime.of(2026, 12, 16, 9, 0, 0));
		setCreatedAt(salary.id(), LocalDateTime.of(2026, 12, 16, 9, 0, 0));

		TransactionPageResponse owned = transactionService.getTransactions(owner.email(), TransactionFilter.defaults());
		assertThat(owned.content()).extracting(TransactionResponse::id)
				.containsExactly(travel.id(), foodLate.id(), salary.id(), foodEarly.id());
		assertThat(owned.totalElements()).isEqualTo(4);
		assertThat(transactionService.getTransactions(empty.email(), TransactionFilter.defaults()).content()).isEmpty();

		assertThat(ids(owner.email(), filter(null, TransactionType.INCOME, null, null, null, null, null)))
				.containsExactly(salary.id());
		assertThat(ids(owner.email(), filter(null, TransactionType.EXPENSE, null, null, null, null, null)))
				.containsExactly(travel.id(), foodLate.id(), foodEarly.id());
		assertThat(ids(owner.email(), filter(null, null, owner.foodId(), null, null, null, null)))
				.containsExactly(foodLate.id(), foodEarly.id());
		assertThat(transactionService.getTransactions(owner.email(),
				filter(null, null, other.foodId(), null, null, null, null)).content()).isEmpty();
		assertThat(transactionService.getTransactions(owner.email(),
				filter(null, null, 9_000_000_000L, null, null, null, null)).content()).isEmpty();
		assertThat(ids(owner.email(), filter(null, null, null, LocalDate.of(2026, 12, 12), null, null, null)))
				.containsExactly(travel.id(), foodLate.id(), salary.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, LocalDate.of(2026, 12, 12), null, null)))
				.containsExactly(salary.id(), foodEarly.id());
		assertThat(ids(owner.email(), filter(null, TransactionType.EXPENSE, owner.foodId(), LocalDate.of(2026, 12, 10),
				LocalDate.of(2026, 12, 16), null, null))).containsExactly(foodLate.id(), foodEarly.id());

		assertThat(ids(owner.email(), filter(null, null, null, null, null, "amount", "ASC")))
				.containsExactly(foodEarly.id(), travel.id(), foodLate.id(), salary.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "amount", "DESC")))
				.containsExactly(salary.id(), travel.id(), foodLate.id(), foodEarly.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "transactionDate", "ASC")))
				.containsExactly(foodEarly.id(), salary.id(), travel.id(), foodLate.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "createdAt", "ASC")))
				.containsExactly(foodEarly.id(), foodLate.id(), salary.id(), travel.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "createdAt", "DESC")))
				.containsExactly(salary.id(), travel.id(), foodLate.id(), foodEarly.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "id", "DESC")))
				.containsExactly(salary.id(), travel.id(), foodLate.id(), foodEarly.id());
		assertThat(ids(owner.email(), filter(null, null, null, null, null, "id", "ASC")))
				.containsExactly(foodEarly.id(), foodLate.id(), travel.id(), salary.id());

		TransactionPageResponse first = transactionService.getTransactions(owner.email(),
				new TransactionFilter(0, 2, null, null, null, null, null, null));
		TransactionPageResponse second = transactionService.getTransactions(owner.email(),
				new TransactionFilter(1, 2, null, null, null, null, null, null));
		TransactionPageResponse missing = transactionService.getTransactions(owner.email(),
				new TransactionFilter(9, 2, null, null, null, null, null, null));
		assertThat(first.content()).extracting(TransactionResponse::id).containsExactly(travel.id(), foodLate.id());
		assertThat(second.content()).extracting(TransactionResponse::id).containsExactly(salary.id(), foodEarly.id());
		assertThat(missing.content()).isEmpty();
		assertThat(missing.totalElements()).isEqualTo(4);
		assertThat(missing.totalPages()).isEqualTo(2);
	}

	@Test
	void i33AndI36_categoryRenameIsVisibleAndMappingDoesNotRequireOpenSession() {
		Fixture owner = persistOwner();
		TransactionResponse created = create(owner, "15.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 16));
		categoryService.updateCategory(owner.email(), owner.foodId(),
				new CategoryUpdateRequest("Groceries", TransactionType.EXPENSE, null));

		assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
		TransactionResponse retrieved = transactionService.getTransaction(owner.email(), created.id());
		TransactionPageResponse listed = transactionService.getTransactions(owner.email(), TransactionFilter.defaults());

		assertThat(retrieved.categoryName()).isEqualTo("Groceries");
		assertThat(listed.content().get(0).categoryName()).isEqualTo("Groceries");
		assertThat(listed.content().get(0).categoryId()).isEqualTo(owner.foodId());
	}

	@Test
	void i34AndI35_corruptedCrossOwnerCategoryReferenceIsExcludedFromReads() {
		Fixture owner = persistOwner();
		Fixture other = persistOwner();
		TransactionResponse valid = create(owner, "11.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 16));
		TransactionResponse corrupted = create(owner, "22.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 15));
		jdbcTemplate.update("UPDATE transactions SET category_id = ? WHERE id = ?", other.foodId(), corrupted.id());

		assertThatThrownBy(() -> transactionService.getTransaction(owner.email(), corrupted.id()))
				.isInstanceOf(TransactionNotFoundException.class);
		TransactionPageResponse listed = transactionService.getTransactions(owner.email(), TransactionFilter.defaults());
		assertThat(listed.content()).extracting(TransactionResponse::id).containsExactly(valid.id());
		assertThat(listed.totalElements()).isEqualTo(1);
		assertThat(listed.content()).extracting(TransactionResponse::categoryId).doesNotContain(other.foodId());
	}

	@Test
	void i37_createUsesSpringManagedReadCommittedTransaction() throws Exception {
		assertThat(AopUtils.isAopProxy(transactionService)).isTrue();
		TransactionAttributeSource source = new AnnotationTransactionAttributeSource();
		TransactionAttribute create = attribute(source, "createTransaction", String.class, TransactionRequest.class);
		TransactionAttribute update = attribute(source, "updateTransaction", String.class, Long.class,
				TransactionRequest.class);
		TransactionAttribute delete = attribute(source, "deleteTransaction", String.class, Long.class);
		TransactionAttribute get = attribute(source, "getTransaction", String.class, Long.class);
		TransactionAttribute list = attribute(source, "getTransactions", String.class, TransactionFilter.class);

		assertThat(create.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
		assertThat(create.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRED);
		assertThat(create.isReadOnly()).isFalse();
		assertThat(update.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
		assertThat(update.isReadOnly()).isFalse();
		assertThat(delete.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
		assertThat(delete.isReadOnly()).isFalse();
		assertThat(get.isReadOnly()).isTrue();
		assertThat(list.isReadOnly()).isTrue();

		Fixture owner = persistOwner();
		assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
		TransactionResponse created = create(owner, "9.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 16));
		assertThat(reload(created.id()).getId()).isEqualTo(created.id());
	}

	@Test
	void i38_failureAfterPersistRollsBackTheInsertedRow() {
		Fixture owner = persistOwner();
		doAnswer(invocation -> {
			Transaction transaction = invocation.getArgument(0);
			entityManager.persist(transaction);
			entityManager.flush();
			throw new IllegalStateException("forced persistence failure");
		}).when(transactionRepository).saveAndFlush(any(Transaction.class));

		assertThatThrownBy(() -> create(owner, "13.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 16))).isInstanceOf(IllegalStateException.class)
				.hasMessage("forced persistence failure");
		assertThat(transactionsOf(owner.email())).isEmpty();
	}

	@Test
	void i39_paginatedMappingAvoidsPerRowCategoryLoads() {
		Fixture owner = persistOwner();
		create(owner, "10.00", TransactionType.EXPENSE, owner.foodId(), LocalDate.of(2026, 12, 10));
		create(owner, "20.00", TransactionType.EXPENSE, owner.travelId(), LocalDate.of(2026, 12, 11));
		create(owner, "30.00", TransactionType.INCOME, owner.salaryId(), LocalDate.of(2026, 12, 12));

		SessionFactory sessionFactory = entityManagerFactory.unwrap(SessionFactory.class);
		Statistics statistics = sessionFactory.getStatistics();
		boolean previouslyEnabled = statistics.isStatisticsEnabled();
		statistics.setStatisticsEnabled(true);
		try {
			statistics.clear();
			TransactionPageResponse page = transactionService.getTransactions(owner.email(),
					TransactionFilter.defaults());
			assertThat(page.content()).hasSize(3);
			assertThat(page.content()).extracting(TransactionResponse::categoryName)
					.containsExactlyInAnyOrder("Food", "Travel", "Salary");
			assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(4);
		}
		finally {
			statistics.setStatisticsEnabled(previouslyEnabled);
		}
	}

	@Test
	void i40_serviceCreatedTransactionKeepsCategoryInUseProtection() {
		Fixture owner = persistOwner();
		create(owner, "14.00", TransactionType.EXPENSE, owner.foodId(), LocalDate.of(2026, 12, 16));

		assertThatThrownBy(() -> categoryService.deleteCategory(owner.email(), owner.foodId()))
				.isInstanceOf(CategoryInUseException.class);
		assertThat(categoryRepository.findByIdAndUserId(owner.foodId(), owner.userId())).isPresent();
	}

	@Test
	void updateI01ThroughI08AndI35I36_replacementPersistsAndRemainsOwnerScoped() {
		Fixture owner = persistOwner();
		Fixture other = persistOwner();
		TransactionResponse created = transactionService.createTransaction(owner.email(),
				request("25.50", TransactionType.EXPENSE, "Lunch", LocalDate.of(2026, 12, 16), owner.foodId()));
		Transaction before = reload(created.id());

		TransactionResponse updated = transactionService.updateTransaction(owner.email(), created.id(),
				request("40.00", TransactionType.EXPENSE, null, LocalDate.of(2026, 12, 18), owner.travelId()));
		Transaction after = reload(created.id());

		assertThat(updated.id()).isEqualTo(created.id());
		assertThat(after.getId()).isEqualTo(created.id());
		assertThat(after.getUser().getId()).isEqualTo(owner.userId());
		assertThat(after.getCreatedAt()).isEqualTo(before.getCreatedAt());
		assertThat(after.getAmount()).isEqualByComparingTo("40.00");
		assertThat(after.getDescription()).isNull();
		assertThat(after.getTransactionDate()).isEqualTo(LocalDate.of(2026, 12, 18));
		assertThat(after.getCategory().getId()).isEqualTo(owner.travelId());
		assertThat(updated.amount()).isEqualByComparingTo(after.getAmount());
		assertThat(updated.categoryId()).isEqualTo(after.getCategory().getId());
		assertThat(updated.categoryName()).isEqualTo("Travel");
		assertThat(updated.createdAt()).isEqualTo(after.getCreatedAt());
		assertThatThrownBy(() -> transactionService.getTransaction(other.email(), created.id()))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThat(ids(owner.email(), filter(null, TransactionType.EXPENSE, owner.travelId(),
				LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 18), "amount", "ASC")))
				.containsExactly(created.id());

		TransactionResponse income = transactionService.updateTransaction(owner.email(), created.id(),
				request("1000.00", TransactionType.INCOME, "Salary", LocalDate.of(2026, 12, 18), owner.salaryId()));
		assertThat(reload(created.id()).getType()).isEqualTo(TransactionType.INCOME);
		assertThat(income.categoryName()).isEqualTo("Salary");
	}

	@Test
	void updateI09ThroughI14_rejectedUpdatesLeaveTheStoredRowUnchanged() {
		Fixture owner = persistOwner();
		Fixture other = persistOwner();
		TransactionResponse created = transactionService.createTransaction(owner.email(),
				request("25.50", TransactionType.EXPENSE, "Lunch", LocalDate.of(2026, 12, 16), owner.foodId()));
		TransactionResponse foreign = transactionService.createTransaction(other.email(),
				request("18.00", TransactionType.EXPENSE, "Bus", LocalDate.of(2026, 12, 16), other.foodId()));

		assertThatThrownBy(() -> transactionService.updateTransaction(owner.email(), foreign.id(),
				request("10.00", TransactionType.EXPENSE, null, LocalDate.of(2026, 12, 16), owner.foodId())))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThatThrownBy(() -> transactionService.updateTransaction(owner.email(), 9_000_000_000L,
				request("10.00", TransactionType.EXPENSE, null, LocalDate.of(2026, 12, 16), owner.foodId())))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThatThrownBy(() -> transactionService.updateTransaction(owner.email(), created.id(),
				request("10.00", TransactionType.EXPENSE, null, LocalDate.of(2026, 12, 16), other.foodId())))
				.isInstanceOf(CategoryNotFoundException.class);
		assertThatThrownBy(() -> transactionService.updateTransaction(owner.email(), created.id(),
				request("10.00", TransactionType.EXPENSE, null, LocalDate.of(2026, 12, 16), 9_000_000_000L)))
				.isInstanceOf(CategoryNotFoundException.class);
		assertThatThrownBy(() -> transactionService.updateTransaction(owner.email(), created.id(),
				request("10.00", TransactionType.INCOME, null, LocalDate.of(2026, 12, 16), owner.foodId())))
				.isInstanceOf(TransactionTypeMismatchException.class);
		assertThatThrownBy(() -> transactionService.updateTransaction(owner.email(), created.id(),
				request("0.00", TransactionType.EXPENSE, null, LocalDate.of(2026, 12, 16), owner.foodId())))
				.hasMessage("Transaction request is invalid");

		Transaction unchanged = reload(created.id());
		assertThat(unchanged.getAmount()).isEqualByComparingTo("25.50");
		assertThat(unchanged.getType()).isEqualTo(TransactionType.EXPENSE);
		assertThat(unchanged.getDescription()).isEqualTo("Lunch");
		assertThat(unchanged.getCategory().getId()).isEqualTo(owner.foodId());
		assertThat(reload(foreign.id()).getAmount()).isEqualByComparingTo("18.00");
	}

	@Test
	void updateI15_failureAfterFlushRollsBackChangedFields() {
		Fixture owner = persistOwner();
		TransactionResponse created = transactionService.createTransaction(owner.email(),
				request("25.50", TransactionType.EXPENSE, "Lunch", LocalDate.of(2026, 12, 16), owner.foodId()));
		doAnswer(invocation -> {
			entityManager.flush();
			throw new IllegalStateException("forced update failure");
		}).when(transactionRepository).saveAndFlush(any(Transaction.class));

		assertThatThrownBy(() -> transactionService.updateTransaction(owner.email(), created.id(),
				request("99.00", TransactionType.EXPENSE, "Changed", LocalDate.of(2026, 12, 18), owner.travelId())))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("forced update failure");

		Transaction restored = reload(created.id());
		assertThat(restored.getAmount()).isEqualByComparingTo("25.50");
		assertThat(restored.getDescription()).isEqualTo("Lunch");
		assertThat(restored.getTransactionDate()).isEqualTo(LocalDate.of(2026, 12, 16));
		assertThat(restored.getCategory().getId()).isEqualTo(owner.foodId());
	}

	@Test
	void deleteI16ThroughI23_hardDeleteRemovesOnlyTheTargetRow() {
		Fixture owner = persistOwner();
		Fixture other = persistOwner();
		TransactionResponse first = create(owner, "10.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 16));
		TransactionResponse second = create(owner, "20.00", TransactionType.EXPENSE, owner.travelId(),
				LocalDate.of(2026, 12, 17));
		TransactionResponse foreign = create(other, "30.00", TransactionType.EXPENSE, other.foodId(),
				LocalDate.of(2026, 12, 16));

		transactionService.deleteTransaction(owner.email(), first.id());

		assertThat(transactionRepository.findById(first.id())).isEmpty();
		assertThatThrownBy(() -> transactionService.getTransaction(owner.email(), first.id()))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThat(transactionService.getTransactions(owner.email(), TransactionFilter.defaults()).content())
				.extracting(TransactionResponse::id)
				.containsExactly(second.id());
		assertThatThrownBy(() -> transactionService.deleteTransaction(owner.email(), first.id()))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThatThrownBy(() -> transactionService.deleteTransaction(owner.email(), foreign.id()))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThat(reload(foreign.id()).getAmount()).isEqualByComparingTo("30.00");
		assertThat(categoryRepository.findByIdAndUserId(owner.foodId(), owner.userId())).isPresent();
		assertThat(userRepository.findByEmail(owner.email())).isPresent();
		assertThat(reload(second.id()).getId()).isEqualTo(second.id());
	}

	@Test
	void deleteI24_failureAfterFlushRollsBackTheDeletedRow() {
		Fixture owner = persistOwner();
		TransactionResponse created = create(owner, "16.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 16));
		doAnswer(invocation -> {
			Transaction transaction = invocation.getArgument(0);
			Transaction managed = entityManager.contains(transaction) ? transaction : entityManager.merge(transaction);
			entityManager.remove(managed);
			entityManager.flush();
			throw new IllegalStateException("forced delete failure");
		}).when(transactionRepository).delete(any(Transaction.class));

		assertThatThrownBy(() -> transactionService.deleteTransaction(owner.email(), created.id()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("forced delete failure");
		assertThat(reload(created.id()).getAmount()).isEqualByComparingTo("16.00");
	}

	@Test
	void categoryI25ThroughI30_referenceProtectionFollowsReassignmentAndFinalDelete() {
		Fixture owner = persistOwner();
		TransactionResponse created = create(owner, "14.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 16));

		assertThatThrownBy(() -> categoryService.deleteCategory(owner.email(), owner.foodId()))
				.isInstanceOf(CategoryInUseException.class);

		transactionService.updateTransaction(owner.email(), created.id(),
				request("14.00", TransactionType.EXPENSE, null, LocalDate.of(2026, 12, 16), owner.travelId()));
		categoryService.deleteCategory(owner.email(), owner.foodId());
		assertThat(categoryRepository.findByIdAndUserId(owner.foodId(), owner.userId())).isEmpty();
		assertThatThrownBy(() -> categoryService.deleteCategory(owner.email(), owner.travelId()))
				.isInstanceOf(CategoryInUseException.class);
		assertThatThrownBy(() -> categoryService.updateCategory(owner.email(), owner.travelId(),
				new CategoryUpdateRequest("Travel", TransactionType.INCOME, null)))
				.isInstanceOf(CategoryInUseException.class);

		transactionService.deleteTransaction(owner.email(), created.id());
		categoryService.updateCategory(owner.email(), owner.travelId(),
				new CategoryUpdateRequest("Travel", TransactionType.INCOME, null));
		categoryService.deleteCategory(owner.email(), owner.travelId());
		assertThat(categoryRepository.findByIdAndUserId(owner.travelId(), owner.userId())).isEmpty();
	}

	@Test
	void updateAndDeleteI31I32_corruptedCrossOwnerAssociationIsInaccessible() {
		Fixture owner = persistOwner();
		Fixture other = persistOwner();
		TransactionResponse created = create(owner, "22.00", TransactionType.EXPENSE, owner.foodId(),
				LocalDate.of(2026, 12, 16));
		jdbcTemplate.update("UPDATE transactions SET category_id = ? WHERE id = ?", other.foodId(), created.id());

		assertThatThrownBy(() -> transactionService.updateTransaction(owner.email(), created.id(),
				request("23.00", TransactionType.EXPENSE, null, LocalDate.of(2026, 12, 16), owner.foodId())))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThatThrownBy(() -> transactionService.deleteTransaction(owner.email(), created.id()))
				.isInstanceOf(TransactionNotFoundException.class);
		assertThat(reload(created.id()).getCategory().getId()).isEqualTo(other.foodId());
	}

	@Test
	void futureTransactionDateIsRejectedAgainstUtcClock() {
		Fixture owner = persistOwner();
		LocalDate tomorrow = LocalDate.now(ZoneOffset.UTC).plusDays(1);

		assertThatThrownBy(() -> create(owner, "10.00", TransactionType.EXPENSE, owner.foodId(), tomorrow))
				.hasMessage("Transaction request is invalid");
		assertThat(transactionsOf(owner.email())).isEmpty();
	}

	private TransactionResponse create(Fixture owner, String amount, TransactionType type, Long categoryId,
			LocalDate date) {
		return transactionService.createTransaction(owner.email(), request(amount, type, null, date, categoryId));
	}

	private void setCreatedAt(Long id, LocalDateTime createdAt) {
		jdbcTemplate.update("UPDATE transactions SET created_at = ? WHERE id = ?", createdAt, id);
	}

	private List<Long> ids(String email, TransactionFilter filter) {
		return transactionService.getTransactions(email, filter).content().stream().map(TransactionResponse::id).toList();
	}

	private static TransactionFilter filter(Integer page, TransactionType type, Long categoryId, LocalDate startDate,
			LocalDate endDate, String sortBy, String sortDirection) {
		return new TransactionFilter(page, null, type, categoryId, startDate, endDate, sortBy, sortDirection);
	}

	private static TransactionRequest request(String amount, TransactionType type, String description, LocalDate date,
			Long categoryId) {
		return new TransactionRequest(new BigDecimal(amount), type, description, date, categoryId);
	}

	private Fixture persistOwner() {
		String email = "txn-service-" + UUID.randomUUID() + "@example.com";
		emails.add(email);
		transactionTemplate.executeWithoutResult(status ->
				userRepository.saveAndFlush(new User("Owner", email, FIXTURE_PASSWORD, Role.USER)));
		CategoryResponse food = categoryService.createCategory(email,
				new CategoryCreateRequest("Food", TransactionType.EXPENSE, null));
		CategoryResponse travel = categoryService.createCategory(email,
				new CategoryCreateRequest("Travel", TransactionType.EXPENSE, null));
		CategoryResponse salary = categoryService.createCategory(email,
				new CategoryCreateRequest("Salary", TransactionType.INCOME, null));
		Long userId = transactionTemplate.execute(status -> userRepository.findByEmail(email).orElseThrow().getId());
		return new Fixture(email, userId, food.id(), travel.id(), salary.id());
	}

	private Transaction reload(Long transactionId) {
		return transactionTemplate.execute(status -> {
			Transaction transaction = transactionRepository.findById(transactionId).orElseThrow();
			transaction.getUser().getId();
			transaction.getCategory().getId();
			return transaction;
		});
	}

	private List<Transaction> transactionsOf(String email) {
		return transactionTemplate.execute(status -> {
			User owner = userRepository.findByEmail(email).orElseThrow();
			return new ArrayList<>(transactionRepository.findByUserId(owner.getId()));
		});
	}

	private TransactionAttribute attribute(TransactionAttributeSource source, String name, Class<?>... parameterTypes)
			throws NoSuchMethodException {
		Method method = TransactionService.class.getMethod(name, parameterTypes);
		TransactionAttribute attribute = source.getTransactionAttribute(method, TransactionService.class);
		assertThat(attribute).isNotNull();
		return attribute;
	}

	private record Fixture(String email, Long userId, Long foodId, Long travelId, Long salaryId) {
	}

}
