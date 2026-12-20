package com.expensetracker.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import com.expensetracker.entity.Category;
import com.expensetracker.entity.Role;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;

import jakarta.persistence.LockModeType;

@DataJpaTest
@ActiveProfiles("test")
class CategoryRepositoryQueryTest {

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TransactionRepository transactionRepository;

	@Autowired
	private TestEntityManager entityManager;

	private User owner;

	private User otherUser;

	private User emptyUser;

	private Category alphaExpense;

	private Category middleExpense;

	private Category zuluIncome;

	private Category marketIncome;

	private Category marketExpense;

	private Category groceries;

	private Category cafe;

	private Category cafeLower;

	private Category otherAlpha;

	private Category otherGroceries;

	@BeforeEach
	void setUp() {
		owner = userRepository.save(new User("Owner", "query-owner@example.com", "secret"));
		otherUser = userRepository.save(new User("Other", "query-other@example.com", "secret"));
		emptyUser = userRepository.save(new User("Empty", "query-empty@example.com", "secret"));
		entityManager.flush();

		alphaExpense = categoryRepository.save(new Category("Alpha", TransactionType.EXPENSE, owner));
		middleExpense = categoryRepository.save(new Category("Middle", TransactionType.EXPENSE, owner));
		zuluIncome = categoryRepository.save(new Category("Zulu", TransactionType.INCOME, owner));
		marketIncome = categoryRepository.save(new Category("Market", TransactionType.INCOME, owner));
		marketExpense = categoryRepository.save(new Category("Market", TransactionType.EXPENSE, owner));
		groceries = categoryRepository.save(new Category("Groceries", TransactionType.EXPENSE, owner));
		cafe = categoryRepository.save(new Category("Cafe", TransactionType.EXPENSE, owner));
		cafeLower = categoryRepository.save(new Category("cafe", TransactionType.EXPENSE, owner));
		otherAlpha = categoryRepository.save(new Category("Alpha", TransactionType.EXPENSE, otherUser));
		otherGroceries = categoryRepository.save(new Category("Groceries", TransactionType.EXPENSE, otherUser));
		entityManager.flush();
		entityManager.clear();

		owner = userRepository.findById(owner.getId()).orElseThrow();
		otherUser = userRepository.findById(otherUser.getId()).orElseThrow();
		emptyUser = userRepository.findById(emptyUser.getId()).orElseThrow();
		alphaExpense = categoryRepository.findById(alphaExpense.getId()).orElseThrow();
		middleExpense = categoryRepository.findById(middleExpense.getId()).orElseThrow();
		zuluIncome = categoryRepository.findById(zuluIncome.getId()).orElseThrow();
		marketIncome = categoryRepository.findById(marketIncome.getId()).orElseThrow();
		marketExpense = categoryRepository.findById(marketExpense.getId()).orElseThrow();
		groceries = categoryRepository.findById(groceries.getId()).orElseThrow();
		cafe = categoryRepository.findById(cafe.getId()).orElseThrow();
		cafeLower = categoryRepository.findById(cafeLower.getId()).orElseThrow();
		otherAlpha = categoryRepository.findById(otherAlpha.getId()).orElseThrow();
		otherGroceries = categoryRepository.findById(otherGroceries.getId()).orElseThrow();
	}

	@Test
	void orderedList_returnsOnlyTheOwnersCategoriesSortedByName() {
		List<Category> categories = categoryRepository.findByUserIdOrderByNameAscIdAsc(owner.getId());

		assertThat(categories).extracting(Category::getId).containsExactly(
				alphaExpense.getId(),
				cafe.getId(),
				groceries.getId(),
				marketIncome.getId(),
				marketExpense.getId(),
				middleExpense.getId(),
				zuluIncome.getId(),
				cafeLower.getId());
		assertThat(categories).allMatch(category -> category.getUser().getId().equals(owner.getId()));
		assertThat(categories).extracting(Category::getType).contains(TransactionType.INCOME, TransactionType.EXPENSE);
		assertThat(categories).extracting(Category::getId)
				.doesNotContain(otherAlpha.getId(), otherGroceries.getId());
	}

	@Test
	void orderedList_isEmptyWhenTheUserHasNoCategories() {
		assertThat(categoryRepository.findByUserIdOrderByNameAscIdAsc(emptyUser.getId())).isEmpty();
	}

	@Test
	void orderedList_breaksEqualNamesByAscendingId() {
		List<Long> marketIds = categoryRepository.findByUserIdOrderByNameAscIdAsc(owner.getId()).stream()
				.filter(category -> "Market".equals(category.getName()))
				.map(Category::getId)
				.toList();

		assertThat(marketIds).containsExactly(marketIncome.getId(), marketExpense.getId());
		assertThat(marketIncome.getId()).isLessThan(marketExpense.getId());
		assertThat(marketIncome.getType()).isEqualTo(TransactionType.INCOME);
		assertThat(marketExpense.getType()).isEqualTo(TransactionType.EXPENSE);
	}

	@Test
	void filteredList_returnsOnlyTheRequestedOwnedTypeInNameOrder() {
		List<Category> expenses = categoryRepository.findByUserIdAndTypeOrderByNameAscIdAsc(owner.getId(),
				TransactionType.EXPENSE);
		List<Category> income = categoryRepository.findByUserIdAndTypeOrderByNameAscIdAsc(owner.getId(),
				TransactionType.INCOME);

		assertThat(expenses).extracting(Category::getId).containsExactly(
				alphaExpense.getId(),
				cafe.getId(),
				groceries.getId(),
				marketExpense.getId(),
				middleExpense.getId(),
				cafeLower.getId());
		assertThat(expenses).allMatch(category -> category.getType() == TransactionType.EXPENSE
				&& category.getUser().getId().equals(owner.getId()));
		assertThat(income).extracting(Category::getId).containsExactly(marketIncome.getId(), zuluIncome.getId());
		assertThat(income).allMatch(category -> category.getType() == TransactionType.INCOME);
	}

	@Test
	void filteredList_excludesOtherUsersAndIsEmptyWhenTheTypeIsAbsent() {
		assertThat(categoryRepository.findByUserIdAndTypeOrderByNameAscIdAsc(owner.getId(), TransactionType.EXPENSE))
				.extracting(Category::getId)
				.doesNotContain(otherAlpha.getId(), otherGroceries.getId());
		assertThat(categoryRepository.findByUserIdAndTypeOrderByNameAscIdAsc(emptyUser.getId(), TransactionType.INCOME))
				.isEmpty();
		assertThat(categoryRepository.findByUserIdAndTypeOrderByNameAscIdAsc(emptyUser.getId(), TransactionType.EXPENSE))
				.isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "Groceries", "GROCERIES", "groceries", "GrOcErIeS" })
	void duplicateCheck_matchesOwnedNameIgnoringCase(String candidate) {
		assertThat(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(owner.getId(), candidate,
				TransactionType.EXPENSE)).isTrue();
	}

	@Test
	void duplicateCheck_rejectsOtherTypeOtherOwnerAndUnknownName() {
		assertThat(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(owner.getId(), "Groceries",
				TransactionType.INCOME)).isFalse();
		assertThat(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(otherUser.getId(), "Alpha",
				TransactionType.INCOME)).isFalse();
		assertThat(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(owner.getId(), "Missing",
				TransactionType.EXPENSE)).isFalse();
		assertThat(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(emptyUser.getId(), "Groceries",
				TransactionType.EXPENSE)).isFalse();
	}

	@Test
	void duplicateCheckExcludingId_ignoresTheCurrentCategoryIncludingCase() {
		assertThat(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(owner.getId(), "Groceries",
				TransactionType.EXPENSE, groceries.getId())).isFalse();
		assertThat(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(owner.getId(), "GROCERIES",
				TransactionType.EXPENSE, groceries.getId())).isFalse();
	}

	@Test
	void duplicateCheckExcludingId_detectsAnotherOwnedCaseVariant() {
		assertThat(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(owner.getId(), "Cafe",
				TransactionType.EXPENSE, cafe.getId())).isTrue();
		assertThat(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(owner.getId(), "cafe",
				TransactionType.EXPENSE, cafeLower.getId())).isTrue();
	}

	@Test
	void duplicateCheckExcludingId_ignoresForeignCategoriesAndOtherTypes() {
		assertThat(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(owner.getId(), "Groceries",
				TransactionType.EXPENSE, groceries.getId())).isFalse();
		assertThat(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(owner.getId(), "Market",
				TransactionType.EXPENSE, marketExpense.getId())).isFalse();
		assertThat(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(otherUser.getId(), "Groceries",
				TransactionType.EXPENSE, otherGroceries.getId())).isFalse();
	}

	@Test
	void nonLockingLookup_returnsOnlyTheOwnedCategory() {
		assertThat(categoryRepository.findByIdAndUserId(groceries.getId(), owner.getId()))
				.get()
				.extracting(Category::getId, category -> category.getUser().getId(), Category::getType)
				.containsExactly(groceries.getId(), owner.getId(), TransactionType.EXPENSE);
		assertThat(categoryRepository.findByIdAndUserId(groceries.getId(), otherUser.getId())).isEmpty();
	}

	@Test
	void lockingLookup_returnsTheOwnedCategoryAndLocksIt() {
		Category locked = categoryRepository.findOwnedByIdForUpdate(alphaExpense.getId(), owner.getId()).orElseThrow();

		assertThat(locked.getId()).isEqualTo(alphaExpense.getId());
		assertThat(locked.getUser().getId()).isEqualTo(owner.getId());
		assertThat(entityManager.getEntityManager().getLockMode(locked)).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
	}

	@Test
	void lockingLookup_isEmptyForForeignAndMissingCategories() {
		assertThat(categoryRepository.findOwnedByIdForUpdate(otherAlpha.getId(), owner.getId())).isEmpty();
		assertThat(categoryRepository.findOwnedByIdForUpdate(9_999_999L, owner.getId())).isEmpty();
	}

	@Test
	void userLock_returnsTheMatchingUserWithoutChangingFields() {
		User locked = userRepository.findByEmailForUpdate(owner.getEmail()).orElseThrow();

		assertThat(locked.getId()).isEqualTo(owner.getId());
		assertThat(locked.getEmail()).isEqualTo("query-owner@example.com");
		assertThat(locked.getName()).isEqualTo("Owner");
		assertThat(locked.getPassword()).isEqualTo("secret");
		assertThat(locked.getRole()).isEqualTo(Role.USER);
		assertThat(entityManager.getEntityManager().getLockMode(locked)).isEqualTo(LockModeType.PESSIMISTIC_WRITE);

		entityManager.clear();
		User reloaded = userRepository.findByEmail(owner.getEmail()).orElseThrow();
		assertThat(reloaded.getName()).isEqualTo("Owner");
		assertThat(reloaded.getEmail()).isEqualTo("query-owner@example.com");
		assertThat(reloaded.getPassword()).isEqualTo("secret");
		assertThat(reloaded.getRole()).isEqualTo(Role.USER);
	}

	@Test
	void userLock_isEmptyForAnUnknownEmail() {
		assertThat(userRepository.findByEmailForUpdate("query-missing@example.com")).isEmpty();
	}

	@Test
	void transactionReference_matchesOnlyCategoriesThatHaveTransactions() {
		saveTransaction(owner, alphaExpense, "10.00");
		saveTransaction(owner, alphaExpense, "12.50");
		saveTransaction(otherUser, otherAlpha, "20.00");
		entityManager.flush();
		entityManager.clear();

		assertThat(transactionRepository.existsByCategoryId(alphaExpense.getId())).isTrue();
		assertThat(transactionRepository.existsByCategoryId(groceries.getId())).isFalse();
		assertThat(transactionRepository.existsByCategoryId(9_999_999L)).isFalse();
		assertThat(transactionRepository.existsByCategoryId(otherAlpha.getId())).isTrue();
		assertThat(transactionRepository.existsByCategoryId(middleExpense.getId())).isFalse();
	}

	private void saveTransaction(User user, Category category, String amount) {
		transactionRepository.save(new Transaction(new BigDecimal(amount), category.getType(), LocalDate.of(2026, 12, 16),
				user, category));
	}

}
