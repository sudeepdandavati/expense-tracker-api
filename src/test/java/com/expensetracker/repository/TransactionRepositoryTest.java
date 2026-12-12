package com.expensetracker.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import com.expensetracker.entity.Category;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

@DataJpaTest
@ActiveProfiles("test")
class TransactionRepositoryTest {

	@Autowired
	private TransactionRepository transactionRepository;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TestEntityManager entityManager;

	private final Validator validator;

	private User owner;
	private User otherUser;
	private Category incomeCategory;
	private Category expenseCategory;
	private Category otherUserCategory;

	TransactionRepositoryTest() {
		ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
		this.validator = factory.getValidator();
	}

	@BeforeEach
	void setUp() {
		owner = userRepository.save(new User("Owner", "txn-owner@example.com", "secret"));
		otherUser = userRepository.save(new User("Other", "txn-other@example.com", "secret"));
		entityManager.flush();

		incomeCategory = categoryRepository.save(new Category("Salary", TransactionType.INCOME, owner));
		expenseCategory = categoryRepository.save(new Category("Food", TransactionType.EXPENSE, owner));
		otherUserCategory = categoryRepository.save(new Category("Rent", TransactionType.EXPENSE, otherUser));
		entityManager.flush();
		entityManager.clear();

		owner = userRepository.findById(owner.getId()).orElseThrow();
		otherUser = userRepository.findById(otherUser.getId()).orElseThrow();
		incomeCategory = categoryRepository.findById(incomeCategory.getId()).orElseThrow();
		expenseCategory = categoryRepository.findById(expenseCategory.getId()).orElseThrow();
		otherUserCategory = categoryRepository.findById(otherUserCategory.getId()).orElseThrow();
	}

	@Test
	void tc12_saveValidIncomeTransaction_transactionSavedSuccessfully() {
		Transaction transaction = new Transaction(new BigDecimal("50000.00"), TransactionType.INCOME,
				LocalDate.of(2026, 1, 1), owner, incomeCategory);

		Transaction saved = transactionRepository.save(transaction);
		entityManager.flush();

		assertThat(saved.getId()).isNotNull();
		assertThat(saved.getAmount()).isEqualByComparingTo("50000.00");
		assertThat(saved.getType()).isEqualTo(TransactionType.INCOME);
	}

	@Test
	void tc13_saveValidExpenseTransaction_transactionSavedSuccessfully() {
		Transaction transaction = new Transaction(new BigDecimal("450.00"), TransactionType.EXPENSE,
				LocalDate.of(2026, 1, 2), owner, expenseCategory);

		Transaction saved = transactionRepository.save(transaction);
		entityManager.flush();

		assertThat(saved.getId()).isNotNull();
		assertThat(saved.getType()).isEqualTo(TransactionType.EXPENSE);
	}

	@Test
	void tc14_saveTransactionWithInvalidAmount_zeroOrNegativeAmountRejected() {
		Transaction zeroAmount = new Transaction(BigDecimal.ZERO, TransactionType.EXPENSE,
				LocalDate.of(2026, 1, 3), owner, expenseCategory);
		Transaction negativeAmount = new Transaction(new BigDecimal("-10.00"), TransactionType.EXPENSE,
				LocalDate.of(2026, 1, 4), owner, expenseCategory);

		assertViolations(zeroAmount);
		assertViolations(negativeAmount);
	}

	@Test
	void tc15_verifyTransactionRelationshipsAndUserSpecificRetrieval_correctRelationshipsReturned() {
		transactionRepository.save(new Transaction(new BigDecimal("50000.00"), TransactionType.INCOME,
				LocalDate.of(2026, 1, 1), owner, incomeCategory));
		transactionRepository.save(new Transaction(new BigDecimal("450.00"), TransactionType.EXPENSE,
				LocalDate.of(2026, 1, 2), owner, expenseCategory));
		transactionRepository.save(new Transaction(new BigDecimal("8000.00"), TransactionType.EXPENSE,
				LocalDate.of(2026, 1, 5), otherUser, otherUserCategory));
		entityManager.flush();
		entityManager.clear();

		assertThat(transactionRepository.findByUserId(owner.getId())).hasSize(2);
		assertThat(transactionRepository.findByUserId(otherUser.getId())).hasSize(1);
		assertThat(transactionRepository.findByUserIdAndType(owner.getId(), TransactionType.INCOME)).hasSize(1);

		Transaction loaded = transactionRepository.findByIdAndUserId(
				transactionRepository.findByUserId(owner.getId()).get(0).getId(), owner.getId()).orElseThrow();
		assertThat(loaded.getUser().getId()).isEqualTo(owner.getId());
		assertThat(loaded.getCategory().getUser().getId()).isEqualTo(owner.getId());

		assertThat(transactionRepository.findByUserIdAndTransactionDateBetween(owner.getId(),
				LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31))).hasSize(2);
	}

	private void assertViolations(Transaction transaction) {
		Set<ConstraintViolation<Transaction>> violations = validator.validate(transaction);
		assertThat(violations).isNotEmpty();
		assertThat(violations.stream().anyMatch(v -> "amount".equals(v.getPropertyPath().toString()))).isTrue();
	}

}