package com.expensetracker.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.test.context.ActiveProfiles;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.entity.Category;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;

import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceUnitUtil;

@DataJpaTest
@ActiveProfiles("test")
class TransactionRepositoryQueryTest {

	@Autowired
	private TransactionRepository transactionRepository;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TestEntityManager entityManager;

	private User owner;
	private User otherUser;
	private User emptyUser;
	private Category salary;
	private Category food;
	private Category travel;
	private Category otherRent;
	private Transaction ownerIncome;
	private Transaction ownerExpenseEarly;
	private Transaction ownerExpenseLate;
	private Transaction otherExpense;

	@BeforeEach
	void setUp() {
		owner = userRepository.save(new User("Owner", "repo-owner@example.com", "secret"));
		otherUser = userRepository.save(new User("Other", "repo-other@example.com", "secret"));
		emptyUser = userRepository.save(new User("Empty", "repo-empty@example.com", "secret"));
		entityManager.flush();

		salary = categoryRepository.save(new Category("Salary", TransactionType.INCOME, owner));
		food = categoryRepository.save(new Category("Food", TransactionType.EXPENSE, owner));
		travel = categoryRepository.save(new Category("Travel", TransactionType.EXPENSE, owner));
		otherRent = categoryRepository.save(new Category("Rent", TransactionType.EXPENSE, otherUser));
		entityManager.flush();

		ownerIncome = save(owner, salary, TransactionType.INCOME, "1000.00", LocalDate.of(2026, 1, 10));
		ownerExpenseEarly = save(owner, food, TransactionType.EXPENSE, "25.50", LocalDate.of(2026, 1, 5));
		ownerExpenseLate = save(owner, travel, TransactionType.EXPENSE, "80.00", LocalDate.of(2026, 1, 20));
		otherExpense = save(otherUser, otherRent, TransactionType.EXPENSE, "500.00", LocalDate.of(2026, 1, 12));
		entityManager.flush();
		entityManager.clear();

		owner = userRepository.findById(owner.getId()).orElseThrow();
		otherUser = userRepository.findById(otherUser.getId()).orElseThrow();
		emptyUser = userRepository.findById(emptyUser.getId()).orElseThrow();
		salary = categoryRepository.findById(salary.getId()).orElseThrow();
		food = categoryRepository.findById(food.getId()).orElseThrow();
		travel = categoryRepository.findById(travel.getId()).orElseThrow();
		otherRent = categoryRepository.findById(otherRent.getId()).orElseThrow();
	}

	@Test
	void r01_retrievesAnOwnedTransaction() {
		assertThat(transactionRepository.findByIdAndUserId(ownerIncome.getId(), owner.getId()))
				.get()
				.extracting(Transaction::getId)
				.isEqualTo(ownerIncome.getId());
	}

	@Test
	void r02_missingTransactionReturnsEmpty() {
		assertThat(transactionRepository.findByIdAndUserId(9_999_999L, owner.getId())).isEmpty();
	}

	@Test
	void r03_ownerScopedQueryDoesNotReturnAForeignTransaction() {
		assertThat(transactionRepository.findByIdAndUserId(otherExpense.getId(), owner.getId())).isEmpty();
	}

	@Test
	void r04AndR05AndR06_ownerScopedListsStayIsolated() {
		Page<Transaction> ownerPage = find(owner.getId(), TransactionFilter.defaults());
		Page<Transaction> otherPage = find(otherUser.getId(), TransactionFilter.defaults());
		Page<Transaction> emptyPage = find(emptyUser.getId(), TransactionFilter.defaults());

		assertThat(ownerPage.getContent()).extracting(Transaction::getId)
				.containsExactlyInAnyOrder(ownerIncome.getId(), ownerExpenseEarly.getId(), ownerExpenseLate.getId());
		assertThat(otherPage.getContent()).extracting(Transaction::getId).containsExactly(otherExpense.getId());
		assertThat(emptyPage.getContent()).isEmpty();
		assertThat(emptyPage.getTotalElements()).isZero();
	}

	@Test
	void r07AndR08_nullAndNonpositiveOwnerIdsAreRejected() {
		assertThatThrownBy(() -> TransactionSpecifications.ownedBy(null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("owner id");
		assertThatThrownBy(() -> TransactionSpecifications.from(0L, TransactionFilter.defaults()))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> TransactionSpecifications.from(-3L, TransactionFilter.defaults()))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void r40AndR41AndR42_ownerScopedWriteLockLookup() {
		Transaction locked = transactionRepository.findOwnedByIdForUpdate(ownerIncome.getId(), owner.getId())
				.orElseThrow();

		assertThat(locked.getId()).isEqualTo(ownerIncome.getId());
		assertThat(entityManager.getEntityManager().getLockMode(locked)).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
		assertThat(transactionRepository.findOwnedByIdForUpdate(otherExpense.getId(), owner.getId())).isEmpty();
		assertThat(transactionRepository.findOwnedByIdForUpdate(9_999_999L, owner.getId())).isEmpty();
	}

	@Test
	void r43AndR44AndR48_existsByCategoryIdKeepsGlobalReferenceSemantics() {
		assertThat(transactionRepository.existsByCategoryId(food.getId())).isTrue();
		assertThat(transactionRepository.existsByCategoryId(otherRent.getId())).isTrue();
		assertThat(transactionRepository.existsByCategoryId(salary.getId())).isTrue();
		Category unused = categoryRepository.save(new Category("Unused", TransactionType.EXPENSE, owner));
		entityManager.flush();
		assertThat(transactionRepository.existsByCategoryId(unused.getId())).isFalse();
		assertThat(transactionRepository.existsByCategoryId(9_999_999L)).isFalse();
	}

	@Test
	void r45AndR46AndR47_categoryAssociationIsFetchedWithoutPerRowLoads() {
		entityManager.clear();
		Transaction loaded = transactionRepository.findByIdAndUserId(ownerExpenseEarly.getId(), owner.getId())
				.orElseThrow();
		PersistenceUnitUtil loadedState = entityManager.getEntityManager().getEntityManagerFactory()
				.getPersistenceUnitUtil();
		assertThat(loadedState.isLoaded(loaded, "category")).isTrue();
		assertThat(loaded.getCategory().getId()).isEqualTo(food.getId());
		assertThat(loaded.getCategory().getName()).isEqualTo("Food");
		assertThat(loadedState.isLoaded(loaded, "user")).isFalse();

		entityManager.clear();
		Statistics statistics = statistics();
		statistics.clear();
		Page<Transaction> page = find(owner.getId(), TransactionFilter.defaults());
		page.getContent().forEach(transaction -> {
			assertThat(loadedState.isLoaded(transaction, "category")).isTrue();
			assertThat(transaction.getCategory().getName()).isNotBlank();
		});
		assertThat(page.getTotalElements()).isEqualTo(3);
		assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(3);
	}

	@Test
	void inconsistentCrossOwnerCategoryReferenceIsExcludedFromUserFacingReads() {
		Transaction inconsistent = save(owner, food, TransactionType.EXPENSE, "12.00", LocalDate.of(2026, 1, 8));
		entityManager.flush();
		entityManager.getEntityManager()
				.createNativeQuery("UPDATE transactions SET category_id = ? WHERE id = ?")
				.setParameter(1, otherRent.getId())
				.setParameter(2, inconsistent.getId())
				.executeUpdate();
		entityManager.flush();
		entityManager.clear();

		assertThat(transactionRepository.findByIdAndUserId(ownerIncome.getId(), owner.getId())).isPresent();
		assertThat(transactionRepository.findByIdAndUserId(otherExpense.getId(), owner.getId())).isEmpty();
		assertThat(transactionRepository.findByIdAndUserId(inconsistent.getId(), owner.getId())).isEmpty();

		Page<Transaction> unfiltered = find(owner.getId(), TransactionFilter.defaults());
		assertThat(unfiltered.getContent()).extracting(Transaction::getId)
				.containsExactlyInAnyOrder(ownerIncome.getId(), ownerExpenseEarly.getId(), ownerExpenseLate.getId())
				.doesNotContain(inconsistent.getId());
		assertThat(unfiltered.getTotalElements()).isEqualTo(3);
		assertThat(transactionRepository.count(TransactionSpecifications.ownedBy(owner.getId()))).isEqualTo(3);

		Page<Transaction> filtered = find(owner.getId(),
				new TransactionFilter(null, null, TransactionType.EXPENSE, otherRent.getId(), null, null, null, null));
		assertThat(filtered.getContent()).isEmpty();
		assertThat(filtered.getTotalElements()).isZero();

		Page<Transaction> outOfRange = find(owner.getId(),
				new TransactionFilter(9, 2, null, null, null, null, null, null));
		assertThat(outOfRange.getContent()).isEmpty();
		assertThat(outOfRange.getTotalElements()).isEqualTo(3);

		assertThat(transactionRepository.existsByCategoryId(otherRent.getId())).isTrue();

		entityManager.clear();
		Statistics statistics = statistics();
		statistics.clear();
		Page<Transaction> fetched = find(owner.getId(), TransactionFilter.defaults());
		PersistenceUnitUtil loadedState = entityManager.getEntityManager().getEntityManagerFactory()
				.getPersistenceUnitUtil();
		fetched.getContent().forEach(transaction -> {
			assertThat(loadedState.isLoaded(transaction, "category")).isTrue();
			assertThat(transaction.getCategory().getId()).isIn(salary.getId(), food.getId(), travel.getId());
		});
		assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(3);
	}

	@Test
	void existingFindByUserIdRemainsCompatible() {
		assertThat(transactionRepository.findByUserId(owner.getId())).hasSize(3);
		assertThat(transactionRepository.findByUserIdAndType(owner.getId(), TransactionType.INCOME)).hasSize(1);
		assertThat(transactionRepository.findByUserIdAndTransactionDateBetween(owner.getId(),
				LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31))).hasSize(3);
	}

	private Page<Transaction> find(Long ownerId, TransactionFilter filter) {
		return transactionRepository.findAll(TransactionSpecifications.from(ownerId, filter),
				TransactionPageRequests.from(filter));
	}

	private Transaction save(User user, Category category, TransactionType type, String amount, LocalDate date) {
		return transactionRepository.save(new Transaction(new BigDecimal(amount), type, date, user, category));
	}

	private Statistics statistics() {
		SessionFactory sessionFactory = entityManager.getEntityManager().getEntityManagerFactory()
				.unwrap(SessionFactory.class);
		Statistics statistics = sessionFactory.getStatistics();
		statistics.setStatisticsEnabled(true);
		return statistics;
	}

}
