package com.expensetracker.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import com.expensetracker.entity.Category;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;

@DataJpaTest
@ActiveProfiles("test")
class CategoryRepositoryTest {

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TestEntityManager entityManager;

	private User owner;
	private User otherUser;

	@BeforeEach
	void setUp() {
		owner = userRepository.save(new User("Owner", "owner@example.com", "secret"));
		otherUser = userRepository.save(new User("Other", "other@example.com", "secret"));
		entityManager.flush();
		entityManager.clear();
		owner = userRepository.findById(owner.getId()).orElseThrow();
		otherUser = userRepository.findById(otherUser.getId()).orElseThrow();
	}

	@Test
	void tc09_saveCategoryWithValidUser_categorySavedSuccessfully() {
		Category category = categoryRepository.save(new Category("Food", TransactionType.EXPENSE, owner));
		entityManager.flush();

		assertThat(category.getId()).isNotNull();
		assertThat(category.getUser().getId()).isEqualTo(owner.getId());
	}

	@Test
	void tc10_saveDuplicateCategoryForSameUserAndType_duplicateCategoryRejected() {
		categoryRepository.save(new Category("Food", TransactionType.EXPENSE, owner));
		entityManager.flush();
		entityManager.clear();

		User reloadedOwner = userRepository.findById(owner.getId()).orElseThrow();

		assertThatThrownBy(() -> categoryRepository.saveAndFlush(
				new Category("Food", TransactionType.EXPENSE, reloadedOwner)))
				.isInstanceOf(DataIntegrityViolationException.class);

		entityManager.clear();
		assertThat(categoryRepository.existsByUserIdAndNameAndType(owner.getId(), "Food", TransactionType.EXPENSE))
				.isTrue();
	}

	@Test
	void tc11_retrieveCategoriesByUserId_onlyMatchingUserCategoriesReturned() {
		categoryRepository.save(new Category("Food", TransactionType.EXPENSE, owner));
		categoryRepository.save(new Category("Salary", TransactionType.INCOME, owner));
		categoryRepository.save(new Category("Food", TransactionType.EXPENSE, otherUser));
		entityManager.flush();
		entityManager.clear();

		assertThat(categoryRepository.findByUserId(owner.getId())).hasSize(2);
		assertThat(categoryRepository.findByUserId(otherUser.getId())).hasSize(1);
		assertThat(categoryRepository.findByUserIdAndType(owner.getId(), TransactionType.INCOME)).hasSize(1);
		assertThat(categoryRepository.findByIdAndUserId(
				categoryRepository.findByUserId(owner.getId()).get(0).getId(), owner.getId())).isPresent();
	}

}