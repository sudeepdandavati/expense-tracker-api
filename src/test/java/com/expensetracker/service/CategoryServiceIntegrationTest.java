package com.expensetracker.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionAttribute;
import org.springframework.transaction.interceptor.TransactionAttributeSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import org.springframework.dao.DataIntegrityViolationException;

import com.expensetracker.dto.request.CategoryCreateRequest;
import com.expensetracker.dto.request.CategoryUpdateRequest;
import com.expensetracker.dto.response.CategoryResponse;
import com.expensetracker.entity.Category;
import com.expensetracker.entity.Role;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;
import com.expensetracker.exception.CategoryInUseException;
import com.expensetracker.exception.CategoryNotFoundException;
import com.expensetracker.exception.DuplicateCategoryException;
import com.expensetracker.repository.CategoryRepository;
import com.expensetracker.repository.TransactionRepository;
import com.expensetracker.repository.UserRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class CategoryServiceIntegrationTest {

	private static final String FIXTURE_PASSWORD = "secret";

	@Autowired
	private CategoryService categoryService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private TransactionRepository transactionRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private TransactionTemplate transactionTemplate;

	private final List<String> emails = new ArrayList<>();

	@BeforeEach
	void setUp() {
		transactionTemplate = new TransactionTemplate(transactionManager);
	}

	@AfterEach
	void deleteFixtures() {
		transactionTemplate.executeWithoutResult(status -> {
			for (String email : emails) {
				userRepository.findByEmail(email).ifPresent(user -> {
					transactionRepository.deleteAll(transactionRepository.findByUserId(user.getId()));
					transactionRepository.flush();
					categoryRepository.deleteAll(categoryRepository.findByUserIdOrderByNameAscIdAsc(user.getId()));
					categoryRepository.flush();
					userRepository.delete(user);
				});
			}
		});
		emails.clear();
	}

	@Test
	void createPersistsOwnerTypeTimestampsAndNullDescription() {
		String email = persistUser("Owner", Role.USER);
		assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

		CategoryResponse expense = categoryService.createCategory(email,
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null));
		CategoryResponse income = categoryService.createCategory(email,
				new CategoryCreateRequest("Salary", TransactionType.INCOME, "   "));

		Category persistedExpense = reload(email, expense.id());
		Category persistedIncome = reload(email, income.id());

		assertThat(expense.id()).isNotNull().isEqualTo(persistedExpense.getId());
		assertThat(income.id()).isNotNull().isEqualTo(persistedIncome.getId());
		assertThat(persistedExpense.getUser().getId()).isEqualTo(ownerId(email));
		assertThat(persistedIncome.getUser().getId()).isEqualTo(ownerId(email));
		assertThat(persistedExpense.getName()).isEqualTo("Groceries");
		assertThat(persistedExpense.getType()).isEqualTo(TransactionType.EXPENSE);
		assertThat(persistedExpense.getDescription()).isNull();
		assertThat(persistedIncome.getName()).isEqualTo("Salary");
		assertThat(persistedIncome.getType()).isEqualTo(TransactionType.INCOME);
		assertThat(persistedIncome.getDescription()).isNull();
		assertThat(persistedExpense.getCreatedAt()).isNotNull();
		assertThat(persistedExpense.getUpdatedAt()).isNotNull();
		assertThat(expense.createdAt()).isEqualTo(persistedExpense.getCreatedAt());
		assertThat(expense.updatedAt()).isEqualTo(persistedExpense.getUpdatedAt());
		assertThat(expense.description()).isNull();
		assertThat(income.description()).isNull();
	}

	@Test
	void createPersistsNormalizedNameAndDescription() {
		String email = persistUser("Owner", Role.USER);

		CategoryResponse response = categoryService.createCategory(email,
				new CategoryCreateRequest("  Café  ", TransactionType.EXPENSE, "\u3000Weekly  shop\u00A0"));

		Category persisted = reload(email, response.id());
		assertThat(response.name()).isEqualTo("Café");
		assertThat(response.description()).isEqualTo("Weekly  shop");
		assertThat(persisted.getName()).isEqualTo("Café");
		assertThat(persisted.getDescription()).isEqualTo("Weekly  shop");
		assertThat(persisted.getUser().getId()).isEqualTo(ownerId(email));
	}

	@ParameterizedTest
	@ValueSource(strings = { "Groceries", "groceries", "  Groceries  ", "\u00A0Groceries\u3000" })
	void duplicateNameVariantsAreRejectedWithoutAnotherRow(String secondName) {
		String email = persistUser("Owner", Role.USER);
		categoryService.createCategory(email, new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null));

		assertThatThrownBy(() -> categoryService.createCategory(email,
				new CategoryCreateRequest(secondName, TransactionType.EXPENSE, "other")))
				.isInstanceOf(DuplicateCategoryException.class)
				.hasMessage(DuplicateCategoryException.MESSAGE);

		List<Category> stored = categoriesOf(email);
		assertThat(stored).hasSize(1);
		assertThat(stored.get(0).getName()).isEqualTo("Groceries");
		assertThat(stored.get(0).getDescription()).isNull();
	}

	@Test
	void sameNameWithDifferentTypeAndDifferentOwnerIsAllowed() {
		String first = persistUser("First", Role.USER);
		String second = persistUser("Second", Role.USER);

		CategoryResponse expense = categoryService.createCategory(first,
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null));
		CategoryResponse income = categoryService.createCategory(first,
				new CategoryCreateRequest("Groceries", TransactionType.INCOME, null));
		CategoryResponse otherOwner = categoryService.createCategory(second,
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null));

		assertThat(categoriesOf(first)).extracting(Category::getType)
				.containsExactly(TransactionType.EXPENSE, TransactionType.INCOME);
		assertThat(categoriesOf(second)).hasSize(1);
		assertThat(reload(first, expense.id()).getUser().getId()).isEqualTo(ownerId(first));
		assertThat(reload(first, income.id()).getType()).isEqualTo(TransactionType.INCOME);
		assertThat(reload(second, otherOwner.id()).getUser().getId()).isEqualTo(ownerId(second));
	}

	@Test
	void listsAndFiltersStayInsideTheAuthenticatedOwner() {
		String userA = persistUser("User A", Role.USER);
		String userB = persistUser("User B", Role.USER);
		String empty = persistUser("Empty", Role.USER);
		CategoryResponse alpha = categoryService.createCategory(userA,
				new CategoryCreateRequest("Alpha", TransactionType.EXPENSE, null));
		CategoryResponse payA = categoryService.createCategory(userA,
				new CategoryCreateRequest("Pay", TransactionType.INCOME, null));
		categoryService.createCategory(userB, new CategoryCreateRequest("Rent", TransactionType.EXPENSE, null));
		categoryService.createCategory(userB, new CategoryCreateRequest("Pay", TransactionType.INCOME, null));

		assertThat(categoryService.getCategories(userA, null)).extracting(CategoryResponse::id)
				.containsExactly(alpha.id(), payA.id());
		assertThat(categoryService.getCategories(userB, null)).extracting(CategoryResponse::name)
				.containsExactly("Pay", "Rent");
		assertThat(categoryService.getCategories(userA, TransactionType.INCOME)).extracting(CategoryResponse::id)
				.containsExactly(payA.id());
		assertThat(categoryService.getCategories(userA, TransactionType.EXPENSE)).extracting(CategoryResponse::name)
				.containsExactly("Alpha");
		assertThat(categoryService.getCategories(userB, TransactionType.EXPENSE)).extracting(CategoryResponse::name)
				.containsExactly("Rent");
		assertThat(categoryService.getCategories(empty, null)).isEmpty();
		assertThat(categoryService.getCategories(empty, TransactionType.INCOME)).isEmpty();
	}

	@Test
	void retrievalHidesForeignAndMissingCategoriesFromAdminsAndUsers() {
		String ownerEmail = persistUser("Owner", Role.USER);
		String otherEmail = persistUser("Other", Role.USER);
		String adminEmail = persistUser("Admin", Role.ADMIN);
		CategoryResponse owned = categoryService.createCategory(ownerEmail,
				new CategoryCreateRequest("Rent", TransactionType.EXPENSE, "Home"));
		CategoryResponse foreign = categoryService.createCategory(otherEmail,
				new CategoryCreateRequest("Travel", TransactionType.EXPENSE, null));

		CategoryResponse loaded = categoryService.getCategoryById(ownerEmail, owned.id());
		assertThat(loaded).isEqualTo(owned);

		assertThatThrownBy(() -> categoryService.getCategoryById(ownerEmail, foreign.id()))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);
		assertThatThrownBy(() -> categoryService.getCategoryById(ownerEmail, 9_000_000_000L))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);
		assertThatThrownBy(() -> categoryService.getCategoryById(adminEmail, foreign.id()))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);
		assertThat(categoriesOf(otherEmail)).extracting(Category::getId).containsExactly(foreign.id());
	}

	@Test
	void listsCategoriesByNameThenId() {
		String email = persistUser("Owner", Role.USER);
		CategoryResponse zulu = categoryService.createCategory(email,
				new CategoryCreateRequest("Zulu", TransactionType.EXPENSE, null));
		CategoryResponse alpha = categoryService.createCategory(email,
				new CategoryCreateRequest("Alpha", TransactionType.EXPENSE, null));
		CategoryResponse marketIncome = categoryService.createCategory(email,
				new CategoryCreateRequest("Market", TransactionType.INCOME, null));
		CategoryResponse marketExpense = categoryService.createCategory(email,
				new CategoryCreateRequest("Market", TransactionType.EXPENSE, null));

		assertThat(categoryService.getCategories(email, null)).extracting(CategoryResponse::id)
				.containsExactly(alpha.id(), marketIncome.id(), marketExpense.id(), zulu.id());
		assertThat(marketIncome.id()).isLessThan(marketExpense.id());
	}

	@Test
	void committedCreateSurvivesAndDuplicateOrReadLeavesStoredRowUnchanged() {
		String email = persistUser("Owner", Role.USER);
		assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

		CategoryResponse created = categoryService.createCategory(email,
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, "Food"));
		Category before = reload(email, created.id());

		assertThatThrownBy(() -> categoryService.createCategory(email,
				new CategoryCreateRequest("GROCERIES", TransactionType.EXPENSE, "changed")))
				.isInstanceOf(DuplicateCategoryException.class);
		categoryService.getCategories(email, null);
		categoryService.getCategoryById(email, created.id());

		Category after = reload(email, created.id());
		assertThat(categoriesOf(email)).hasSize(1);
		assertThat(after.getName()).isEqualTo(before.getName());
		assertThat(after.getDescription()).isEqualTo("Food");
		assertThat(after.getCreatedAt()).isEqualTo(before.getCreatedAt());
		assertThat(after.getUpdatedAt()).isEqualTo(before.getUpdatedAt());
	}

	@Test
	void missingAuthenticatedUserFailsBeforeCategoryAccess() {
		assertThatThrownBy(() -> categoryService.getCategories("missing-" + UUID.randomUUID() + "@example.com", null))
				.isInstanceOf(UsernameNotFoundException.class)
				.hasMessage("User not found");
	}

	@Test
	void serviceProxyDeclaresReadCommittedCreateAndReadOnlyQueries() throws Exception {
		assertThat(AopUtils.isAopProxy(categoryService)).isTrue();
		TransactionAttributeSource source = new AnnotationTransactionAttributeSource();

		TransactionAttribute create = attribute(source, "createCategory", String.class, CategoryCreateRequest.class);
		assertThat(create.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
		assertThat(create.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRED);

		TransactionAttribute list = attribute(source, "getCategories", String.class, TransactionType.class);
		TransactionAttribute get = attribute(source, "getCategoryById", String.class, Long.class);
		assertThat(list.isReadOnly()).isTrue();
		assertThat(get.isReadOnly()).isTrue();

		TransactionAttribute update = attribute(source, "updateCategory", String.class, Long.class, CategoryUpdateRequest.class);
		TransactionAttribute delete = attribute(source, "deleteCategory", String.class, Long.class);
		assertThat(update.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
		assertThat(delete.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
		assertThat(update.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRED);
		assertThat(delete.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRED);
		assertThat(update.isReadOnly()).isFalse();
		assertThat(delete.isReadOnly()).isFalse();
	}

	@Test
	void updatePersistsNormalizedReplacementClearsDescriptionAndChangesUnusedType() {
		String email = persistUser("Owner", Role.USER);
		CategoryResponse created = categoryService.createCategory(email,
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, "Old"));
		Category before = reload(email, created.id());

		CategoryResponse renamed = categoryService.updateCategory(email, created.id(),
				new CategoryUpdateRequest("  Café  ", TransactionType.EXPENSE, "\u3000Weekly  shop\u00A0"));
		Category persisted = reload(email, created.id());

		assertThat(renamed.id()).isEqualTo(created.id());
		assertThat(persisted.getId()).isEqualTo(created.id());
		assertThat(persisted.getUser().getId()).isEqualTo(ownerId(email));
		assertThat(persisted.getCreatedAt()).isEqualTo(before.getCreatedAt());
		assertThat(renamed.createdAt()).isEqualTo(before.getCreatedAt());
		assertThat(renamed.name()).isEqualTo("Café");
		assertThat(persisted.getName()).isEqualTo("Café");
		assertThat(persisted.getDescription()).isEqualTo("Weekly  shop");
		assertThat(renamed.updatedAt()).isNotNull().isEqualTo(persisted.getUpdatedAt());

		CategoryResponse changed = categoryService.updateCategory(email, created.id(),
				new CategoryUpdateRequest("Café", TransactionType.INCOME, " \u00A0 "));
		Category after = reload(email, created.id());
		assertThat(after.getDescription()).isNull();
		assertThat(after.getType()).isEqualTo(TransactionType.INCOME);
		assertThat(after.getCreatedAt()).isEqualTo(before.getCreatedAt());
		assertThat(after.getUser().getId()).isEqualTo(ownerId(email));
		assertThat(changed.updatedAt()).isNotNull().isEqualTo(after.getUpdatedAt());
	}

	@Test
	void unchangedNameAndCaseOnlyRenameSucceed() {
		String email = persistUser("Owner", Role.USER);
		CategoryResponse created = categoryService.createCategory(email,
				new CategoryCreateRequest("groceries", TransactionType.EXPENSE, "Food"));
		Category before = reload(email, created.id());

		CategoryResponse unchanged = categoryService.updateCategory(email, created.id(),
				new CategoryUpdateRequest("groceries", TransactionType.EXPENSE, "Food"));
		CategoryResponse renamed = categoryService.updateCategory(email, created.id(),
				new CategoryUpdateRequest("Groceries", TransactionType.EXPENSE, "Food"));
		Category after = reload(email, created.id());

		assertThat(unchanged.id()).isEqualTo(created.id());
		assertThat(after.getName()).isEqualTo("Groceries");
		assertThat(after.getType()).isEqualTo(TransactionType.EXPENSE);
		assertThat(after.getDescription()).isEqualTo("Food");
		assertThat(after.getCreatedAt()).isEqualTo(before.getCreatedAt());
		assertThat(after.getUser().getId()).isEqualTo(ownerId(email));
		assertThat(renamed.updatedAt()).isEqualTo(after.getUpdatedAt());
	}

	@ParameterizedTest
	@ValueSource(strings = { "Rent", "rent", "  Rent  ", "\u00A0Rent\u3000" })
	void duplicateUpdatesAreRejectedAndLeaveTheCategoryUnchanged(String requestedName) {
		String email = persistUser("Owner", Role.USER);
		categoryService.createCategory(email, new CategoryCreateRequest("Rent", TransactionType.EXPENSE, "Kept"));
		CategoryResponse food = categoryService.createCategory(email,
				new CategoryCreateRequest("Food", TransactionType.EXPENSE, "Original"));

		assertThatThrownBy(() -> categoryService.updateCategory(email, food.id(),
				new CategoryUpdateRequest(requestedName, TransactionType.EXPENSE, "Changed")))
				.isInstanceOf(DuplicateCategoryException.class)
				.hasMessage(DuplicateCategoryException.MESSAGE);

		Category stored = reload(email, food.id());
		assertThat(stored.getName()).isEqualTo("Food");
		assertThat(stored.getDescription()).isEqualTo("Original");
		assertThat(stored.getType()).isEqualTo(TransactionType.EXPENSE);
	}

	@Test
	void typeChangeIntoAnExistingCombinationIsRejected() {
		String email = persistUser("Owner", Role.USER);
		CategoryResponse expense = categoryService.createCategory(email,
				new CategoryCreateRequest("Market", TransactionType.EXPENSE, "Stall"));
		categoryService.createCategory(email, new CategoryCreateRequest("Market", TransactionType.INCOME, "Pay"));

		assertThatThrownBy(() -> categoryService.updateCategory(email, expense.id(),
				new CategoryUpdateRequest("Market", TransactionType.INCOME, "Stall")))
				.isInstanceOf(DuplicateCategoryException.class);

		Category stored = reload(email, expense.id());
		assertThat(stored.getType()).isEqualTo(TransactionType.EXPENSE);
		assertThat(stored.getDescription()).isEqualTo("Stall");
		assertThat(categoriesOf(email)).hasSize(2);
	}

	@Test
	void anotherOwnersSameNameDoesNotBlockUpdate() {
		String owner = persistUser("Owner", Role.USER);
		String other = persistUser("Other", Role.USER);
		categoryService.createCategory(other, new CategoryCreateRequest("Shared", TransactionType.EXPENSE, null));
		CategoryResponse mine = categoryService.createCategory(owner,
				new CategoryCreateRequest("Mine", TransactionType.EXPENSE, null));

		CategoryResponse updated = categoryService.updateCategory(owner, mine.id(),
				new CategoryUpdateRequest("Shared", TransactionType.EXPENSE, "Own copy"));

		assertThat(updated.name()).isEqualTo("Shared");
		assertThat(reload(owner, mine.id()).getUser().getId()).isEqualTo(ownerId(owner));
		assertThat(categoriesOf(other)).extracting(Category::getName).containsExactly("Shared");
	}

	@Test
	void referencedCategoryAllowsTextChangesAndRejectsTypeChange() {
		String email = persistUser("Owner", Role.USER);
		CategoryResponse category = categoryService.createCategory(email,
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, "Old"));
		TransactionSnapshot transaction = persistTransaction(email, category.id());

		CategoryResponse updated = categoryService.updateCategory(email, category.id(),
				new CategoryUpdateRequest("Market", TransactionType.EXPENSE, "Desk"));
		assertThat(updated.name()).isEqualTo("Market");
		assertThat(updated.description()).isEqualTo("Desk");
		assertThat(updated.type()).isEqualTo(TransactionType.EXPENSE);
		assertThat(reloadTransaction(transaction.id())).isEqualTo(transaction);

		Category beforeRejection = reload(email, category.id());
		assertThatThrownBy(() -> categoryService.updateCategory(email, category.id(),
				new CategoryUpdateRequest("Market", TransactionType.INCOME, "Desk")))
				.isInstanceOfSatisfying(CategoryInUseException.class, exception -> {
					assertThat(exception.reason()).isEqualTo(CategoryInUseException.Reason.TYPE_CHANGE);
					assertThat(exception.getMessage()).isEqualTo(CategoryInUseException.TYPE_CHANGE_MESSAGE);
				});

		Category after = reload(email, category.id());
		assertThat(after.getName()).isEqualTo(beforeRejection.getName());
		assertThat(after.getType()).isEqualTo(TransactionType.EXPENSE);
		assertThat(after.getDescription()).isEqualTo("Desk");
		assertThat(after.getCreatedAt()).isEqualTo(beforeRejection.getCreatedAt());
		assertThat(reloadTransaction(transaction.id())).isEqualTo(transaction);
	}

	@Test
	void foreignMissingAndAdminUpdatesAreRejected() {
		String owner = persistUser("Owner", Role.USER);
		String other = persistUser("Other", Role.USER);
		String admin = persistUser("Admin", Role.ADMIN);
		CategoryResponse category = categoryService.createCategory(owner,
				new CategoryCreateRequest("Rent", TransactionType.EXPENSE, "Home"));

		assertThatThrownBy(() -> categoryService.updateCategory(other, category.id(),
				new CategoryUpdateRequest("Stolen", TransactionType.EXPENSE, null)))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);
		assertThatThrownBy(() -> categoryService.updateCategory(owner, 9_000_000_000L,
				new CategoryUpdateRequest("Missing", TransactionType.EXPENSE, null)))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);
		assertThatThrownBy(() -> categoryService.updateCategory(admin, category.id(),
				new CategoryUpdateRequest("Override", TransactionType.INCOME, null)))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);

		Category stored = reload(owner, category.id());
		assertThat(stored.getName()).isEqualTo("Rent");
		assertThat(stored.getType()).isEqualTo(TransactionType.EXPENSE);
		assertThat(stored.getDescription()).isEqualTo("Home");
		assertThat(stored.getUser().getId()).isEqualTo(ownerId(owner));
	}

	@Test
	void deleteUnusedCategoryCommitsAndLeavesOwnerAndOtherCategories() {
		String email = persistUser("Owner", Role.USER);
		CategoryResponse keep = categoryService.createCategory(email,
				new CategoryCreateRequest("Keep", TransactionType.INCOME, null));
		CategoryResponse remove = categoryService.createCategory(email,
				new CategoryCreateRequest("Remove", TransactionType.EXPENSE, null));
		assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

		categoryService.deleteCategory(email, remove.id());

		assertThat(categoriesOf(email)).extracting(Category::getId).containsExactly(keep.id());
		assertThatThrownBy(() -> categoryService.getCategoryById(email, remove.id()))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);
		assertThatThrownBy(() -> categoryService.deleteCategory(email, remove.id()))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);
		Boolean ownerRemains = transactionTemplate.execute(status -> userRepository.existsByEmail(email));
		assertThat(ownerRemains).isTrue();
	}

	@Test
	void referencedCategoryDeleteIsRejectedAndKeepsTheTransaction() {
		String email = persistUser("Owner", Role.USER);
		CategoryResponse category = categoryService.createCategory(email,
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, "Food"));
		TransactionSnapshot transaction = persistTransaction(email, category.id());

		assertThatThrownBy(() -> categoryService.deleteCategory(email, category.id()))
				.isInstanceOfSatisfying(CategoryInUseException.class, exception -> {
					assertThat(exception.reason()).isEqualTo(CategoryInUseException.Reason.DELETE);
					assertThat(exception.getMessage()).isEqualTo(CategoryInUseException.DELETE_MESSAGE);
				});

		assertThat(reload(email, category.id()).getName()).isEqualTo("Groceries");
		assertThat(reloadTransaction(transaction.id())).isEqualTo(transaction);
	}

	@Test
	void foreignMissingAndAdminDeletesAreRejected() {
		String owner = persistUser("Owner", Role.USER);
		String other = persistUser("Other", Role.USER);
		String admin = persistUser("Admin", Role.ADMIN);
		CategoryResponse category = categoryService.createCategory(owner,
				new CategoryCreateRequest("Rent", TransactionType.EXPENSE, null));

		assertThatThrownBy(() -> categoryService.deleteCategory(other, category.id()))
				.isInstanceOf(CategoryNotFoundException.class);
		assertThatThrownBy(() -> categoryService.deleteCategory(owner, 9_000_000_000L))
				.isInstanceOf(CategoryNotFoundException.class);
		assertThatThrownBy(() -> categoryService.deleteCategory(admin, category.id()))
				.isInstanceOf(CategoryNotFoundException.class);

		assertThat(reload(owner, category.id()).getUser().getId()).isEqualTo(ownerId(owner));
		assertThat(categoriesOf(owner)).hasSize(1);
	}

	@Test
	void directRepositoryDeleteOfReferencedCategoryRollsBack() {
		String email = persistUser("Owner", Role.USER);
		CategoryResponse category = categoryService.createCategory(email,
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null));
		TransactionSnapshot transaction = persistTransaction(email, category.id());
		Long userId = ownerId(email);

		assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
			Category managed = categoryRepository.findByIdAndUserId(category.id(), userId).orElseThrow();
			categoryRepository.delete(managed);
			categoryRepository.flush();
		})).isInstanceOf(DataIntegrityViolationException.class);

		assertThat(reload(email, category.id()).getId()).isEqualTo(category.id());
		assertThat(reloadTransaction(transaction.id())).isEqualTo(transaction);
	}

	private TransactionAttribute attribute(TransactionAttributeSource source, String name, Class<?>... parameterTypes)
			throws NoSuchMethodException {
		Method method = CategoryService.class.getMethod(name, parameterTypes);
		TransactionAttribute attribute = source.getTransactionAttribute(method, CategoryService.class);
		assertThat(attribute).isNotNull();
		return attribute;
	}

	private String persistUser(String name, Role role) {
		String email = "category-service-" + UUID.randomUUID() + "@example.com";
		emails.add(email);
		transactionTemplate.executeWithoutResult(status ->
				userRepository.saveAndFlush(new User(name, email, FIXTURE_PASSWORD, role)));
		return email;
	}

	private Long ownerId(String email) {
		return transactionTemplate.execute(status -> userRepository.findByEmail(email).orElseThrow().getId());
	}

	private Category reload(String email, Long categoryId) {
		return transactionTemplate.execute(status -> {
			User owner = userRepository.findByEmail(email).orElseThrow();
			Category category = categoryRepository.findByIdAndUserId(categoryId, owner.getId()).orElseThrow();
			category.getUser().getId();
			return category;
		});
	}

	private List<Category> categoriesOf(String email) {
		return transactionTemplate.execute(status -> {
			User owner = userRepository.findByEmail(email).orElseThrow();
			return new ArrayList<>(categoryRepository.findByUserIdOrderByNameAscIdAsc(owner.getId()));
		});
	}

	private TransactionSnapshot persistTransaction(String email, Long categoryId) {
		return transactionTemplate.execute(status -> {
			User owner = userRepository.findByEmail(email).orElseThrow();
			Category category = categoryRepository.findByIdAndUserId(categoryId, owner.getId()).orElseThrow();
			Transaction transaction = new Transaction(new BigDecimal("12.50"), TransactionType.EXPENSE,
					LocalDate.of(2026, 12, 16), owner, category);
			transaction.setDescription("Lunch");
			Transaction saved = transactionRepository.saveAndFlush(transaction);
			return snapshot(saved);
		});
	}

	private TransactionSnapshot reloadTransaction(Long transactionId) {
		return transactionTemplate.execute(status -> snapshot(transactionRepository.findById(transactionId).orElseThrow()));
	}

	private static TransactionSnapshot snapshot(Transaction transaction) {
		return new TransactionSnapshot(
				transaction.getId(),
				transaction.getAmount(),
				transaction.getType(),
				transaction.getDescription(),
				transaction.getTransactionDate(),
				transaction.getCategory().getId(),
				transaction.getUser().getId());
	}

	private record TransactionSnapshot(
			Long id,
			BigDecimal amount,
			TransactionType type,
			String description,
			LocalDate transactionDate,
			Long categoryId,
			Long userId) {
	}

}
