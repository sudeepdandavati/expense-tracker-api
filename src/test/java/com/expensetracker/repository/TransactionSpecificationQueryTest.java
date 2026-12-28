package com.expensetracker.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.entity.Category;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;

@DataJpaTest
@ActiveProfiles("test")
class TransactionSpecificationQueryTest {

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
	private Category salary;
	private Category food;
	private Category travel;
	private Category otherRent;
	private Transaction incomeJan10;
	private Transaction foodJan05;
	private Transaction foodJan15;
	private Transaction travelJan15;
	private Transaction travelJan20;
	private Transaction otherJan12;

	@BeforeEach
	void setUp() {
		owner = userRepository.save(new User("Owner", "spec-owner@example.com", "secret"));
		otherUser = userRepository.save(new User("Other", "spec-other@example.com", "secret"));
		entityManager.flush();

		salary = categoryRepository.save(new Category("Salary", TransactionType.INCOME, owner));
		food = categoryRepository.save(new Category("Food", TransactionType.EXPENSE, owner));
		travel = categoryRepository.save(new Category("Travel", TransactionType.EXPENSE, owner));
		otherRent = categoryRepository.save(new Category("Rent", TransactionType.EXPENSE, otherUser));
		entityManager.flush();

		incomeJan10 = save(owner, salary, TransactionType.INCOME, "1000.00", LocalDate.of(2026, 1, 10));
		foodJan05 = save(owner, food, TransactionType.EXPENSE, "25.50", LocalDate.of(2026, 1, 5));
		foodJan15 = save(owner, food, TransactionType.EXPENSE, "40.00", LocalDate.of(2026, 1, 15));
		travelJan15 = save(owner, travel, TransactionType.EXPENSE, "40.00", LocalDate.of(2026, 1, 15));
		travelJan20 = save(owner, travel, TransactionType.EXPENSE, "80.00", LocalDate.of(2026, 1, 20));
		otherJan12 = save(otherUser, otherRent, TransactionType.EXPENSE, "500.00", LocalDate.of(2026, 1, 12));
		entityManager.flush();
		stamp(incomeJan10.getId(), LocalDateTime.of(2026, 1, 10, 8, 0), LocalDateTime.of(2026, 1, 10, 9, 0));
		stamp(foodJan05.getId(), LocalDateTime.of(2026, 1, 5, 8, 0), LocalDateTime.of(2026, 1, 5, 9, 0));
		stamp(foodJan15.getId(), LocalDateTime.of(2026, 1, 15, 8, 0), LocalDateTime.of(2026, 1, 16, 9, 0));
		stamp(travelJan15.getId(), LocalDateTime.of(2026, 1, 15, 8, 0), LocalDateTime.of(2026, 1, 16, 9, 0));
		stamp(travelJan20.getId(), LocalDateTime.of(2026, 1, 20, 8, 0), LocalDateTime.of(2026, 1, 20, 9, 0));
		entityManager.flush();
		entityManager.clear();
	}

	@Test
	void r09AndR10_filtersByTransactionType() {
		assertThat(ids(find(filter(null, TransactionType.INCOME, null, null, null, null, null))))
				.containsExactly(incomeJan10.getId());
		assertThat(ids(find(filter(null, TransactionType.EXPENSE, null, null, null, null, null))))
				.containsExactly(travelJan20.getId(), travelJan15.getId(), foodJan15.getId(), foodJan05.getId());
	}

	@Test
	void r11AndR12AndR13_categoryFiltersNeverExposeForeignRecords() {
		assertThat(ids(find(filter(null, null, food.getId(), null, null, null, null))))
				.containsExactly(foodJan15.getId(), foodJan05.getId());
		assertThat(find(filter(null, null, 9_999_999L, null, null, null, null)).getContent()).isEmpty();
		assertThat(find(filter(null, null, otherRent.getId(), null, null, null, null)).getContent()).isEmpty();
		assertThat(find(otherUser.getId(), filter(null, null, food.getId(), null, null, null, null)).getContent())
				.isEmpty();
	}

	@Test
	void r14ThroughR18_dateBoundariesAreInclusive() {
		assertThat(ids(find(filter(null, null, null, LocalDate.of(2026, 1, 15), null, null, null))))
				.containsExactly(travelJan20.getId(), travelJan15.getId(), foodJan15.getId());
		assertThat(ids(find(filter(null, null, null, null, LocalDate.of(2026, 1, 15), null, null))))
				.containsExactly(travelJan15.getId(), foodJan15.getId(), incomeJan10.getId(), foodJan05.getId());
		assertThat(ids(find(filter(null, null, null, LocalDate.of(2026, 1, 15), LocalDate.of(2026, 1, 15), null, null))))
				.containsExactly(travelJan15.getId(), foodJan15.getId());
		assertThat(ids(find(filter(null, null, null, LocalDate.of(2026, 1, 10), null, null, null))))
				.containsExactly(travelJan20.getId(), travelJan15.getId(), foodJan15.getId(), incomeJan10.getId());
		assertThat(ids(find(filter(null, null, null, null, LocalDate.of(2026, 1, 10), null, null))))
				.containsExactly(incomeJan10.getId(), foodJan05.getId());
	}

	@Test
	void r19ThroughR23_combinedFiltersAndEmptyMatchesStayOwnerScoped() {
		assertThat(ids(find(filter(null, TransactionType.EXPENSE, food.getId(), null, null, null, null))))
				.containsExactly(foodJan15.getId(), foodJan05.getId());
		assertThat(ids(find(filter(null, TransactionType.EXPENSE, null, LocalDate.of(2026, 1, 15),
				LocalDate.of(2026, 1, 20), null, null))))
				.containsExactly(travelJan20.getId(), travelJan15.getId(), foodJan15.getId());
		assertThat(ids(find(filter(null, TransactionType.EXPENSE, travel.getId(), LocalDate.of(2026, 1, 15),
				LocalDate.of(2026, 1, 20), null, null))))
				.containsExactly(travelJan20.getId(), travelJan15.getId());
		assertThat(find(filter(null, TransactionType.INCOME, food.getId(), null, null, null, null)).getContent())
				.isEmpty();
		assertThat(find(filter(null, TransactionType.EXPENSE, otherRent.getId(), LocalDate.of(2026, 1, 1),
				LocalDate.of(2026, 1, 31), null, null)).getContent()).isEmpty();
		assertThat(transactionRepository.count(TransactionSpecifications.from(owner.getId(),
				filter(null, TransactionType.EXPENSE, travel.getId(), LocalDate.of(2026, 1, 15),
						LocalDate.of(2026, 1, 20), null, null)))).isEqualTo(2);
	}

	@Test
	void r24AndR25_defaultPageUsesTransactionDateDescendingThenIdDescending() {
		Page<Transaction> page = find(TransactionFilter.defaults());

		assertThat(page.getNumber()).isZero();
		assertThat(page.getSize()).isEqualTo(20);
		assertThat(ids(page)).containsExactly(travelJan20.getId(), travelJan15.getId(), foodJan15.getId(),
				incomeJan10.getId(), foodJan05.getId());
	}

	@Test
	void r26_ascendingDateSortUsesDescendingIdTieBreaker() {
		assertThat(ids(find(filter(null, null, null, null, null, "transactionDate", "ASC"))))
				.containsExactly(foodJan05.getId(), incomeJan10.getId(), travelJan15.getId(), foodJan15.getId(),
						travelJan20.getId());
	}

	@Test
	void r27_amountSortUsesDescendingIdTieBreakerForBothDirections() {
		assertThat(ids(find(filter(null, null, null, null, null, "amount", "ASC"))))
				.containsExactly(foodJan05.getId(), travelJan15.getId(), foodJan15.getId(), travelJan20.getId(),
						incomeJan10.getId());
		assertThat(ids(find(filter(null, null, null, null, null, "amount", "DESC"))))
				.containsExactly(incomeJan10.getId(), travelJan20.getId(), travelJan15.getId(), foodJan15.getId(),
						foodJan05.getId());
	}

	@ParameterizedTest
	@CsvSource({
			"createdAt, ASC",
			"createdAt, DESC",
			"id, ASC",
			"id, DESC"
	})
	void r28AndR29_remainingApprovedSortFieldsAreDeterministic(String sortBy, String direction) {
		List<Long> ids = ids(find(filter(null, null, null, null, null, sortBy, direction)));

		assertThat(ids).hasSize(5);
		assertThat(ids).doesNotHaveDuplicates();
		if ("id".equals(sortBy) && "ASC".equals(direction)) {
			assertThat(ids).isSorted();
		}
		if ("id".equals(sortBy) && "DESC".equals(direction)) {
			assertThat(ids).isSortedAccordingTo((left, right) -> Long.compare(right, left));
		}
		if ("createdAt".equals(sortBy) && "ASC".equals(direction)) {
			assertThat(ids).containsExactly(foodJan05.getId(), incomeJan10.getId(), travelJan15.getId(),
					foodJan15.getId(), travelJan20.getId());
		}
		if ("createdAt".equals(sortBy) && "DESC".equals(direction)) {
			assertThat(ids).containsExactly(travelJan20.getId(), travelJan15.getId(), foodJan15.getId(),
					incomeJan10.getId(), foodJan05.getId());
		}
	}

	@Test
	void r30ThroughR37_paginationMetadataCountAndAdjacentPages() {
		TransactionFilter firstFilter = filter(0, 2, null, null, null, null, null, null);
		TransactionFilter middleFilter = filter(1, 2, null, null, null, null, null, null);
		TransactionFilter lastFilter = filter(2, 2, null, null, null, null, null, null);
		TransactionFilter outOfRange = filter(9, 2, null, null, null, null, null, null);

		Page<Transaction> first = find(firstFilter);
		Page<Transaction> middle = find(middleFilter);
		Page<Transaction> last = find(lastFilter);
		Page<Transaction> missing = find(outOfRange);
		User emptyUser = userRepository.save(new User("None", "spec-empty@example.com", "secret"));
		entityManager.flush();
		Page<Transaction> emptyOwner = transactionRepository.findAll(
				TransactionSpecifications.ownedBy(emptyUser.getId()),
				TransactionPageRequests.from(TransactionFilter.defaults()));

		assertThat(first.isFirst()).isTrue();
		assertThat(first.isLast()).isFalse();
		assertThat(first.getTotalElements()).isEqualTo(5);
		assertThat(first.getTotalPages()).isEqualTo(3);
		assertThat(ids(first)).containsExactly(travelJan20.getId(), travelJan15.getId());

		assertThat(middle.isFirst()).isFalse();
		assertThat(middle.isLast()).isFalse();
		assertThat(ids(middle)).containsExactly(foodJan15.getId(), incomeJan10.getId());

		assertThat(last.isLast()).isTrue();
		assertThat(ids(last)).containsExactly(foodJan05.getId());

		assertThat(missing.getContent()).isEmpty();
		assertThat(missing.getNumber()).isEqualTo(9);
		assertThat(missing.getTotalElements()).isEqualTo(5);
		assertThat(missing.getTotalPages()).isEqualTo(3);
		assertThat(missing.isLast()).isTrue();

		assertThat(ids(first)).doesNotContainAnyElementsOf(ids(middle));
		assertThat(ids(middle)).doesNotContainAnyElementsOf(ids(last));

		Page<Transaction> amountFirst = find(filter(0, 2, null, null, null, null, "amount", "ASC"));
		Page<Transaction> amountSecond = find(filter(1, 2, null, null, null, null, "amount", "ASC"));
		assertThat(ids(amountFirst)).containsExactly(foodJan05.getId(), travelJan15.getId());
		assertThat(ids(amountSecond)).containsExactly(foodJan15.getId(), travelJan20.getId());
		assertThat(ids(amountFirst)).doesNotContainAnyElementsOf(ids(amountSecond));

		assertThat(transactionRepository.count(TransactionSpecifications.ownedBy(owner.getId()))).isEqualTo(5);
		assertThat(transactionRepository.count(TransactionSpecifications.from(owner.getId(),
				filter(null, TransactionType.INCOME, null, null, null, null, null)))).isEqualTo(1);
		assertThat(emptyOwner.getContent()).isEmpty();
		assertThat(emptyOwner.getTotalElements()).isZero();
		assertThat(emptyOwner.getTotalPages()).isZero();
	}

	@Test
	void r38_maximumSupportedPageSizeIsAccepted() {
		Page<Transaction> page = find(filter(0, 100, null, null, null, null, null, null));

		assertThat(page.getSize()).isEqualTo(100);
		assertThat(page.getTotalElements()).isEqualTo(5);
		assertThat(page.getContent()).hasSize(5);
	}

	@Test
	void r39_invalidPaginationAndOffsetCannotBypassTheValidator() {
		assertThatThrownBy(() -> TransactionPageRequests.from(filter(-1, 20, null, null, null, null, null, null)))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> TransactionPageRequests.from(filter(0, 0, null, null, null, null, null, null)))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> TransactionPageRequests.from(filter(0, 101, null, null, null, null, null, null)))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> TransactionPageRequests.from(
				filter(Integer.MAX_VALUE, 2, null, null, null, null, null, null)))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> TransactionPageRequests.from(
				filter(0, 20, null, null, null, null, "category.name", "DESC")))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> TransactionPageRequests.from(
				filter(0, 20, null, null, null, null, "updatedAt", "DESC")))
				.isInstanceOf(IllegalArgumentException.class);
	}

	private Page<Transaction> find(TransactionFilter filter) {
		return find(owner.getId(), filter);
	}

	private Page<Transaction> find(Long ownerId, TransactionFilter filter) {
		return transactionRepository.findAll(TransactionSpecifications.from(ownerId, filter),
				TransactionPageRequests.from(filter));
	}

	private static List<Long> ids(Page<Transaction> page) {
		return page.getContent().stream().map(Transaction::getId).toList();
	}

	private static TransactionFilter filter(Integer page, TransactionType type, Long categoryId, LocalDate startDate,
			LocalDate endDate, String sortBy, String sortDirection) {
		return new TransactionFilter(page, null, type, categoryId, startDate, endDate, sortBy, sortDirection);
	}

	private static TransactionFilter filter(Integer page, Integer size, TransactionType type, Long categoryId,
			LocalDate startDate, LocalDate endDate, String sortBy, String sortDirection) {
		return new TransactionFilter(page, size, type, categoryId, startDate, endDate, sortBy, sortDirection);
	}

	private Transaction save(User user, Category category, TransactionType type, String amount, LocalDate date) {
		return transactionRepository.save(new Transaction(new BigDecimal(amount), type, date, user, category));
	}

	private void stamp(Long id, LocalDateTime createdAt, LocalDateTime updatedAt) {
		entityManager.getEntityManager()
				.createNativeQuery("UPDATE transactions SET created_at = ?, updated_at = ? WHERE id = ?")
				.setParameter(1, createdAt)
				.setParameter(2, updatedAt)
				.setParameter(3, id)
				.executeUpdate();
	}

}
