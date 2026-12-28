package com.expensetracker.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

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

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

	private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 16, 10, 0);
	private static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 12, 16, 10, 5);

	@Mock
	private UserRepository userRepository;

	@Mock
	private CategoryRepository categoryRepository;

	@Mock
	private TransactionRepository transactionRepository;

	private CategoryService categoryService;

	@BeforeEach
	void setUp() {
		categoryService = new CategoryService(userRepository, categoryRepository, transactionRepository);
	}

	@Test
	void createExpenseCategoryLocksOwnerBeforeDuplicateCheckAndReturnsPersistedResponse() {
		User owner = user(7L, Role.USER, "owner@example.com");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(7L, "Groceries", TransactionType.EXPENSE))
				.thenReturn(false);
		when(categoryRepository.saveAndFlush(any(Category.class))).thenAnswer(invocation -> {
			Category category = invocation.getArgument(0);
			assertThat(category.getId()).isNull();
			assertThat(category.getCreatedAt()).isNull();
			assertThat(category.getUpdatedAt()).isNull();
			assertThat(category.getUser()).isSameAs(owner);
			assertThat(category.getName()).isEqualTo("Groceries");
			assertThat(category.getType()).isEqualTo(TransactionType.EXPENSE);
			assertThat(category.getDescription()).isEqualTo("Weekly Shop");
			category.setId(41L);
			category.setCreatedAt(CREATED_AT);
			category.setUpdatedAt(UPDATED_AT);
			return category;
		});

		CategoryResponse response = categoryService.createCategory(
				"  Owner@Example.com ",
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, "Weekly Shop"));

		InOrder order = inOrder(userRepository, categoryRepository);
		order.verify(userRepository).findByEmailForUpdate("owner@example.com");
		order.verify(categoryRepository).existsByUserIdAndNameIgnoreCaseAndType(7L, "Groceries", TransactionType.EXPENSE);
		order.verify(categoryRepository).saveAndFlush(any(Category.class));

		assertThat(response.id()).isEqualTo(41L);
		assertThat(response.name()).isEqualTo("Groceries");
		assertThat(response.type()).isEqualTo(TransactionType.EXPENSE);
		assertThat(response.description()).isEqualTo("Weekly Shop");
		assertThat(response.createdAt()).isEqualTo(CREATED_AT);
		assertThat(response.updatedAt()).isEqualTo(UPDATED_AT);
		assertThat(CategoryResponse.class.getRecordComponents())
				.extracting(component -> component.getName())
				.containsExactly("id", "name", "type", "description", "createdAt", "updatedAt");
	}

	@Test
	void createIncomeCategoryPreservesCapitalizationUnicodeAndNormalizedDescription() {
		User owner = user(7L, Role.USER, "owner@example.com");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(7L, "Café", TransactionType.INCOME))
				.thenReturn(false);
		when(categoryRepository.saveAndFlush(any(Category.class))).thenAnswer(invocation -> {
			Category category = invocation.getArgument(0);
			category.setId(42L);
			category.setCreatedAt(CREATED_AT);
			category.setUpdatedAt(UPDATED_AT);
			return category;
		});

		CategoryResponse response = categoryService.createCategory(
				"owner@example.com",
				new CategoryCreateRequest("  Café  ", TransactionType.INCOME, "\u00A0Weekly  shop\u3000"));

		ArgumentCaptor<Category> captor = ArgumentCaptor.forClass(Category.class);
		verify(categoryRepository).saveAndFlush(captor.capture());
		assertThat(captor.getValue().getName()).isEqualTo("Café");
		assertThat(captor.getValue().getType()).isEqualTo(TransactionType.INCOME);
		assertThat(captor.getValue().getDescription()).isEqualTo("Weekly  shop");
		assertThat(captor.getValue().getUser()).isSameAs(owner);
		assertThat(response.id()).isEqualTo(42L);
		assertThat(response.type()).isEqualTo(TransactionType.INCOME);
		assertThat(response.name()).isEqualTo("Café");
		assertThat(response.description()).isEqualTo("Weekly  shop");
	}

	@Test
	void createCategoryStoresNullDescription() {
		User owner = user(7L, Role.USER, "owner@example.com");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(7L, "Rent", TransactionType.EXPENSE))
				.thenReturn(false);
		when(categoryRepository.saveAndFlush(any(Category.class))).thenAnswer(invocation -> invocation.getArgument(0));

		CategoryResponse response = categoryService.createCategory(
				"owner@example.com",
				new CategoryCreateRequest("Rent", TransactionType.EXPENSE, " \u00A0\t "));

		ArgumentCaptor<Category> captor = ArgumentCaptor.forClass(Category.class);
		verify(categoryRepository).saveAndFlush(captor.capture());
		assertThat(captor.getValue().getDescription()).isNull();
		assertThat(response.description()).isNull();
	}

	@Test
	void nullCreateRequestIsRejectedBeforeOwnerLookup() {
		assertThatThrownBy(() -> categoryService.createCategory("owner@example.com", null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("Category create request is required");
		verifyNoInteractions(userRepository, categoryRepository, transactionRepository);
	}

	@Test
	void duplicatePrecheckThrowsAndDoesNotFlush() {
		User owner = user(7L, Role.USER, "owner@example.com");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(7L, "Groceries", TransactionType.EXPENSE))
				.thenReturn(true);

		assertThatThrownBy(() -> categoryService.createCategory(
				"owner@example.com",
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null)))
				.isInstanceOf(DuplicateCategoryException.class)
				.hasMessage(DuplicateCategoryException.MESSAGE);

		verify(categoryRepository).existsByUserIdAndNameIgnoreCaseAndType(7L, "Groceries", TransactionType.EXPENSE);
		verify(categoryRepository, never()).saveAndFlush(any());
		verifyNoMoreInteractions(categoryRepository);
	}

	@Test
	void confirmedCategoryUniqueViolationIsTranslatedAndPreservesCause() {
		User owner = user(7L, Role.USER, "owner@example.com");
		DataIntegrityViolationException integrity = categoryUniqueViolation();
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(7L, "Groceries", TransactionType.EXPENSE))
				.thenReturn(false);
		when(categoryRepository.saveAndFlush(any(Category.class))).thenThrow(integrity);

		assertThatThrownBy(() -> categoryService.createCategory(
				"owner@example.com",
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null)))
				.isInstanceOf(DuplicateCategoryException.class)
				.hasMessage(DuplicateCategoryException.MESSAGE)
				.hasCause(integrity);

		verify(categoryRepository).existsByUserIdAndNameIgnoreCaseAndType(7L, "Groceries", TransactionType.EXPENSE);
		verify(categoryRepository).saveAndFlush(any(Category.class));
		verifyNoMoreInteractions(categoryRepository);
	}

	@ParameterizedTest
	@MethodSource("unrelatedIntegrityViolations")
	void unrelatedIntegrityViolationsAreRethrown(DataIntegrityViolationException integrity) {
		User owner = user(7L, Role.USER, "owner@example.com");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(7L, "Groceries", TransactionType.EXPENSE))
				.thenReturn(false);
		when(categoryRepository.saveAndFlush(any(Category.class))).thenThrow(integrity);

		assertThatThrownBy(() -> categoryService.createCategory(
				"owner@example.com",
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null)))
				.isSameAs(integrity);

		verify(categoryRepository).existsByUserIdAndNameIgnoreCaseAndType(7L, "Groceries", TransactionType.EXPENSE);
		verify(categoryRepository).saveAndFlush(any(Category.class));
		verifyNoMoreInteractions(categoryRepository);
	}

	@ParameterizedTest
	@EnumSource(MissingOwnerCall.class)
	void missingAuthenticatedOwnerDoesNotQueryOrSaveCategories(MissingOwnerCall call) {
		assertThatThrownBy(() -> call.invoke(categoryService))
				.isInstanceOf(UsernameNotFoundException.class)
				.hasMessage("User not found");

		verifyNoInteractions(categoryRepository);
	}

	@Test
	void adminUsesOwnershipScopedRepositoryMethods() {
		User admin = user(9L, Role.ADMIN, "admin@example.com");
		Category owned = savedCategory(3L, "Groceries", TransactionType.EXPENSE, null, admin);
		when(userRepository.findByEmailForUpdate("admin@example.com")).thenReturn(Optional.of(admin));
		when(userRepository.findByEmail("admin@example.com")).thenReturn(Optional.of(admin));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(9L, "Groceries", TransactionType.EXPENSE))
				.thenReturn(false);
		when(categoryRepository.saveAndFlush(any(Category.class))).thenAnswer(invocation -> {
			Category category = invocation.getArgument(0);
			assertThat(category.getUser()).isSameAs(admin);
			category.setId(8L);
			category.setCreatedAt(CREATED_AT);
			category.setUpdatedAt(UPDATED_AT);
			return category;
		});
		when(categoryRepository.findByUserIdOrderByNameAscIdAsc(9L)).thenReturn(List.of(owned));
		when(categoryRepository.findByIdAndUserId(3L, 9L)).thenReturn(Optional.of(owned));

		categoryService.createCategory("admin@example.com",
				new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null));
		List<CategoryResponse> listed = categoryService.getCategories("admin@example.com", null);
		CategoryResponse retrieved = categoryService.getCategoryById("admin@example.com", 3L);

		verify(categoryRepository).existsByUserIdAndNameIgnoreCaseAndType(9L, "Groceries", TransactionType.EXPENSE);
		verify(categoryRepository).findByUserIdOrderByNameAscIdAsc(9L);
		verify(categoryRepository).findByIdAndUserId(3L, 9L);
		verify(categoryRepository, never()).findAll();
		verify(categoryRepository, never()).findById(any());
		assertThat(listed).extracting(CategoryResponse::id).containsExactly(3L);
		assertThat(retrieved.id()).isEqualTo(3L);
	}

	@Test
	void listAllPreservesRepositoryOrderAndMapsEveryField() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category laterName = savedCategory(2L, "Zulu", TransactionType.INCOME, "Pay", owner);
		Category earlierName = savedCategory(5L, "Alpha", TransactionType.EXPENSE, null, owner);
		when(userRepository.findByEmail("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findByUserIdOrderByNameAscIdAsc(7L)).thenReturn(List.of(laterName, earlierName));

		List<CategoryResponse> responses = categoryService.getCategories(" Owner@Example.com ", null);

		assertThat(responses).extracting(CategoryResponse::name).containsExactly("Zulu", "Alpha");
		assertThat(responses.get(0)).isEqualTo(new CategoryResponse(2L, "Zulu", TransactionType.INCOME, "Pay", CREATED_AT, UPDATED_AT));
		assertThat(responses.get(1).description()).isNull();
		verify(userRepository).findByEmail("owner@example.com");
		verify(userRepository, never()).findByEmailForUpdate(any());
		verify(categoryRepository).findByUserIdOrderByNameAscIdAsc(7L);
		verify(categoryRepository, never()).findByUserIdAndTypeOrderByNameAscIdAsc(any(), any());
		verify(categoryRepository, never()).findAll();
		verify(categoryRepository, never()).findById(any());
		verify(categoryRepository, never()).saveAndFlush(any());
	}

	@Test
	void listReturnsEmptyWhenOwnerHasNoCategories() {
		User owner = user(7L, Role.USER, "owner@example.com");
		when(userRepository.findByEmail("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findByUserIdOrderByNameAscIdAsc(7L)).thenReturn(List.of());

		assertThat(categoryService.getCategories("owner@example.com", null)).isEmpty();
	}

	@ParameterizedTest
	@EnumSource(TransactionType.class)
	void listFiltersByTypeWithoutWriteLockOrUnscopedQuery(TransactionType type) {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category match = savedCategory(4L, "Market", type, "Desk", owner);
		when(userRepository.findByEmail("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findByUserIdAndTypeOrderByNameAscIdAsc(7L, type)).thenReturn(List.of(match));

		List<CategoryResponse> responses = categoryService.getCategories("owner@example.com", type);

		assertThat(responses).containsExactly(new CategoryResponse(4L, "Market", type, "Desk", CREATED_AT, UPDATED_AT));
		verify(categoryRepository).findByUserIdAndTypeOrderByNameAscIdAsc(7L, type);
		verify(categoryRepository, never()).findByUserIdOrderByNameAscIdAsc(any());
		verify(categoryRepository, never()).findAll();
		verify(userRepository, never()).findByEmailForUpdate(any());
		verify(categoryRepository, never()).saveAndFlush(any());
	}

	@Test
	void getOwnedCategoryUsesOwnerScopedLookup() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category category = savedCategory(11L, "Rent", TransactionType.EXPENSE, null, owner);
		when(userRepository.findByEmail("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findByIdAndUserId(11L, 7L)).thenReturn(Optional.of(category));

		CategoryResponse response = categoryService.getCategoryById("owner@example.com", 11L);

		assertThat(response).isEqualTo(new CategoryResponse(11L, "Rent", TransactionType.EXPENSE, null, CREATED_AT, UPDATED_AT));
		verify(categoryRepository).findByIdAndUserId(11L, 7L);
		verify(categoryRepository, never()).findById(any());
		verify(userRepository, never()).findByEmailForUpdate(any());
		verify(categoryRepository, never()).saveAndFlush(any());
	}

	@Test
	void missingAndForeignCategoryLookupsThrowTheSameNotFoundException() {
		User owner = user(7L, Role.USER, "owner@example.com");
		when(userRepository.findByEmail("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findByIdAndUserId(any(), any())).thenReturn(Optional.empty());

		assertThatThrownBy(() -> categoryService.getCategoryById("owner@example.com", 99L))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);
		assertThatThrownBy(() -> categoryService.getCategoryById("owner@example.com", 5L))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);

		verify(categoryRepository).findByIdAndUserId(99L, 7L);
		verify(categoryRepository).findByIdAndUserId(5L, 7L);
		verify(categoryRepository, never()).findById(any());
		verify(categoryRepository, never()).saveAndFlush(any());
	}

	@Test
	void updateReplacesNameAndDescriptionWithoutCheckingReferences() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category category = savedCategory(11L, "Groceries", TransactionType.EXPENSE, "Old", owner);
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(category));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				7L, "Café", TransactionType.EXPENSE, 11L)).thenReturn(false);
		when(categoryRepository.saveAndFlush(category)).thenAnswer(invocation -> {
			assertThat(category.getId()).isEqualTo(11L);
			assertThat(category.getUser()).isSameAs(owner);
			assertThat(category.getCreatedAt()).isEqualTo(CREATED_AT);
			assertThat(category.getName()).isEqualTo("Café");
			assertThat(category.getDescription()).isEqualTo("Weekly  shop");
			category.setUpdatedAt(UPDATED_AT);
			return category;
		});

		CategoryResponse response = categoryService.updateCategory(
				"  Owner@Example.com ",
				11L,
				new CategoryUpdateRequest("  Café  ", TransactionType.EXPENSE, "\u00A0Weekly  shop\u3000"));

		InOrder order = inOrder(userRepository, categoryRepository);
		order.verify(userRepository).findByEmailForUpdate("owner@example.com");
		order.verify(categoryRepository).findOwnedByIdForUpdate(11L, 7L);
		order.verify(categoryRepository).existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				7L, "Café", TransactionType.EXPENSE, 11L);
		order.verify(categoryRepository).saveAndFlush(category);
		verify(transactionRepository, never()).existsByCategoryId(any());
		verify(categoryRepository, never()).findById(any());
		assertThat(response).isEqualTo(new CategoryResponse(
				11L, "Café", TransactionType.EXPENSE, "Weekly  shop", CREATED_AT, UPDATED_AT));
	}

	@Test
	void updateClearsDescriptionAndCanChangeTypeWhenUnused() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category category = savedCategory(11L, "Groceries", TransactionType.EXPENSE, "Old", owner);
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(category));
		when(transactionRepository.existsByCategoryId(11L)).thenReturn(false);
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				7L, "Groceries", TransactionType.INCOME, 11L)).thenReturn(false);
		when(categoryRepository.saveAndFlush(category)).thenReturn(category);

		CategoryResponse response = categoryService.updateCategory(
				"owner@example.com",
				11L,
				new CategoryUpdateRequest("Groceries", TransactionType.INCOME, " \u00A0 "));

		assertThat(category.getDescription()).isNull();
		assertThat(category.getType()).isEqualTo(TransactionType.INCOME);
		assertThat(category.getId()).isEqualTo(11L);
		assertThat(category.getCreatedAt()).isEqualTo(CREATED_AT);
		assertThat(response.description()).isNull();
		assertThat(response.type()).isEqualTo(TransactionType.INCOME);

		InOrder order = inOrder(userRepository, categoryRepository, transactionRepository);
		order.verify(userRepository).findByEmailForUpdate("owner@example.com");
		order.verify(categoryRepository).findOwnedByIdForUpdate(11L, 7L);
		order.verify(transactionRepository).existsByCategoryId(11L);
		order.verify(categoryRepository).existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				7L, "Groceries", TransactionType.INCOME, 11L);
		order.verify(categoryRepository).saveAndFlush(category);
	}

	@Test
	void unchangedNameAndCaseOnlyRenameExcludeTheCurrentCategory() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category unchanged = savedCategory(11L, "Groceries", TransactionType.EXPENSE, "Food", owner);
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(unchanged));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				7L, "Groceries", TransactionType.EXPENSE, 11L)).thenReturn(false);
		when(categoryRepository.saveAndFlush(unchanged)).thenReturn(unchanged);

		categoryService.updateCategory("owner@example.com", 11L,
				new CategoryUpdateRequest("Groceries", TransactionType.EXPENSE, "Food"));

		Category renamed = savedCategory(12L, "groceries", TransactionType.EXPENSE, null, owner);
		when(categoryRepository.findOwnedByIdForUpdate(12L, 7L)).thenReturn(Optional.of(renamed));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				7L, "Groceries", TransactionType.EXPENSE, 12L)).thenReturn(false);
		when(categoryRepository.saveAndFlush(renamed)).thenReturn(renamed);

		CategoryResponse response = categoryService.updateCategory("owner@example.com", 12L,
				new CategoryUpdateRequest("Groceries", TransactionType.EXPENSE, null));

		assertThat(response.name()).isEqualTo("Groceries");
		assertThat(renamed.getName()).isEqualTo("Groceries");
		verify(categoryRepository).existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				7L, "Groceries", TransactionType.EXPENSE, 11L);
		verify(categoryRepository).existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				7L, "Groceries", TransactionType.EXPENSE, 12L);
		verify(transactionRepository, never()).existsByCategoryId(any());
	}

	@Test
	void nullUpdateRequestIsRejectedBeforeRepositoryAccess() {
		assertThatThrownBy(() -> categoryService.updateCategory("owner@example.com", 11L, null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("Category update request is required");
		verifyNoInteractions(userRepository, categoryRepository, transactionRepository);
	}

	@Test
	void missingOwnerPreventsUpdateAndDelete() {
		assertThatThrownBy(() -> categoryService.updateCategory(
				"missing@example.com",
				11L,
				new CategoryUpdateRequest("Groceries", TransactionType.EXPENSE, null)))
				.isInstanceOf(UsernameNotFoundException.class)
				.hasMessage("User not found");
		assertThatThrownBy(() -> categoryService.deleteCategory("missing@example.com", 11L))
				.isInstanceOf(UsernameNotFoundException.class)
				.hasMessage("User not found");
		verifyNoInteractions(categoryRepository, transactionRepository);
	}

	@Test
	void missingAndForeignCategoryUpdatesThrowNotFoundWithoutUnscopedLookup() {
		User owner = user(7L, Role.USER, "owner@example.com");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(any(), any())).thenReturn(Optional.empty());

		assertThatThrownBy(() -> categoryService.updateCategory(
				"owner@example.com", 99L, new CategoryUpdateRequest("Groceries", TransactionType.EXPENSE, null)))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);
		assertThatThrownBy(() -> categoryService.updateCategory(
				"owner@example.com", 5L, new CategoryUpdateRequest("Groceries", TransactionType.EXPENSE, null)))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);

		verify(categoryRepository).findOwnedByIdForUpdate(99L, 7L);
		verify(categoryRepository).findOwnedByIdForUpdate(5L, 7L);
		verify(categoryRepository, never()).findById(any());
		verify(categoryRepository, never()).saveAndFlush(any());
		verifyNoInteractions(transactionRepository);
	}

	@Test
	void adminUpdateUsesTheSameOwnershipScope() {
		User admin = user(9L, Role.ADMIN, "admin@example.com");
		Category owned = savedCategory(3L, "Groceries", TransactionType.EXPENSE, null, admin);
		when(userRepository.findByEmailForUpdate("admin@example.com")).thenReturn(Optional.of(admin));
		when(categoryRepository.findOwnedByIdForUpdate(3L, 9L)).thenReturn(Optional.of(owned));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				9L, "Market", TransactionType.EXPENSE, 3L)).thenReturn(false);
		when(categoryRepository.saveAndFlush(owned)).thenReturn(owned);
		when(categoryRepository.findOwnedByIdForUpdate(5L, 9L)).thenReturn(Optional.empty());

		CategoryResponse response = categoryService.updateCategory("admin@example.com", 3L,
				new CategoryUpdateRequest("Market", TransactionType.EXPENSE, null));
		assertThatThrownBy(() -> categoryService.updateCategory("admin@example.com", 5L,
				new CategoryUpdateRequest("Other", TransactionType.INCOME, null)))
				.isInstanceOf(CategoryNotFoundException.class);

		assertThat(response.id()).isEqualTo(3L);
		assertThat(owned.getUser()).isSameAs(admin);
		verify(categoryRepository).findOwnedByIdForUpdate(3L, 9L);
		verify(categoryRepository).findOwnedByIdForUpdate(5L, 9L);
		verify(categoryRepository, never()).findById(any());
	}

	@Test
	void referencedCategoryRejectsTypeChangeWithoutMutationOrFlush() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category category = savedCategory(11L, "Groceries", TransactionType.EXPENSE, "Food", owner);
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(category));
		when(transactionRepository.existsByCategoryId(11L)).thenReturn(true);

		assertThatThrownBy(() -> categoryService.updateCategory(
				"owner@example.com",
				11L,
				new CategoryUpdateRequest("Renamed", TransactionType.INCOME, "Changed")))
				.isInstanceOfSatisfying(CategoryInUseException.class, exception -> {
					assertThat(exception.reason()).isEqualTo(CategoryInUseException.Reason.TYPE_CHANGE);
					assertThat(exception.getMessage()).isEqualTo(CategoryInUseException.TYPE_CHANGE_MESSAGE);
				});

		assertThat(category.getName()).isEqualTo("Groceries");
		assertThat(category.getType()).isEqualTo(TransactionType.EXPENSE);
		assertThat(category.getDescription()).isEqualTo("Food");
		verify(categoryRepository, never()).existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(any(), any(), any(), any());
		verify(categoryRepository, never()).saveAndFlush(any());
	}

	@Test
	void duplicateUpdateDoesNotMutateOrPersist() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category category = savedCategory(11L, "Groceries", TransactionType.EXPENSE, "Food", owner);
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(category));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				7L, "Rent", TransactionType.EXPENSE, 11L)).thenReturn(true);

		assertThatThrownBy(() -> categoryService.updateCategory(
				"owner@example.com", 11L, new CategoryUpdateRequest("Rent", TransactionType.EXPENSE, "Other")))
				.isInstanceOf(DuplicateCategoryException.class)
				.hasMessage(DuplicateCategoryException.MESSAGE);

		assertThat(category.getName()).isEqualTo("Groceries");
		assertThat(category.getDescription()).isEqualTo("Food");
		verify(categoryRepository, never()).saveAndFlush(any());
		verify(transactionRepository, never()).existsByCategoryId(any());
	}

	@Test
	void confirmedUpdateUniqueViolationPreservesCauseAndStops() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category category = savedCategory(11L, "Groceries", TransactionType.EXPENSE, null, owner);
		DataIntegrityViolationException integrity = categoryUniqueViolation();
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(category));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				7L, "Groceries", TransactionType.EXPENSE, 11L)).thenReturn(false);
		when(categoryRepository.saveAndFlush(category)).thenThrow(integrity);

		assertThatThrownBy(() -> categoryService.updateCategory(
				"owner@example.com", 11L, new CategoryUpdateRequest("Groceries", TransactionType.EXPENSE, null)))
				.isInstanceOf(DuplicateCategoryException.class)
				.hasMessage(DuplicateCategoryException.MESSAGE)
				.hasCause(integrity);

		verify(categoryRepository).findOwnedByIdForUpdate(11L, 7L);
		verify(categoryRepository).existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				7L, "Groceries", TransactionType.EXPENSE, 11L);
		verify(categoryRepository).saveAndFlush(category);
		verifyNoMoreInteractions(categoryRepository);
	}

	@ParameterizedTest
	@MethodSource("unrelatedIntegrityViolations")
	void unrelatedUpdateIntegrityViolationsAreRethrown(DataIntegrityViolationException integrity) {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category category = savedCategory(11L, "Groceries", TransactionType.EXPENSE, null, owner);
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(category));
		when(categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				7L, "Groceries", TransactionType.EXPENSE, 11L)).thenReturn(false);
		when(categoryRepository.saveAndFlush(category)).thenThrow(integrity);

		assertThatThrownBy(() -> categoryService.updateCategory(
				"owner@example.com", 11L, new CategoryUpdateRequest("Groceries", TransactionType.EXPENSE, null)))
				.isSameAs(integrity);

		verify(categoryRepository).findOwnedByIdForUpdate(11L, 7L);
		verify(categoryRepository).existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				7L, "Groceries", TransactionType.EXPENSE, 11L);
		verify(categoryRepository).saveAndFlush(category);
		verifyNoMoreInteractions(categoryRepository);
	}

	@Test
	void deleteUnusedCategoryLocksThenChecksThenDeletesAndFlushes() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category category = savedCategory(11L, "Groceries", TransactionType.EXPENSE, null, owner);
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(category));
		when(transactionRepository.existsByCategoryId(11L)).thenReturn(false);

		categoryService.deleteCategory("  Owner@Example.com ", 11L);

		InOrder order = inOrder(userRepository, categoryRepository, transactionRepository);
		order.verify(userRepository).findByEmailForUpdate("owner@example.com");
		order.verify(categoryRepository).findOwnedByIdForUpdate(11L, 7L);
		order.verify(transactionRepository).existsByCategoryId(11L);
		order.verify(categoryRepository).delete(category);
		order.verify(categoryRepository).flush();
		verify(categoryRepository, never()).deleteById(any());
		verify(categoryRepository, never()).findById(any());
		verify(transactionRepository, never()).delete(any(Transaction.class));
		verify(transactionRepository, never()).save(any());
	}

	@Test
	void missingAndForeignDeletesThrowNotFound() {
		User owner = user(7L, Role.USER, "owner@example.com");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(any(), any())).thenReturn(Optional.empty());

		assertThatThrownBy(() -> categoryService.deleteCategory("owner@example.com", 99L))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);
		assertThatThrownBy(() -> categoryService.deleteCategory("owner@example.com", 5L))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage(CategoryNotFoundException.MESSAGE);

		verify(categoryRepository, never()).delete(any());
		verify(categoryRepository, never()).flush();
		verify(categoryRepository, never()).findById(any());
		verify(categoryRepository, never()).deleteById(any());
		verifyNoInteractions(transactionRepository);
	}

	@Test
	void referencedCategoryDeleteIsRejectedBeforeDeleteOrFlush() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category category = savedCategory(11L, "Groceries", TransactionType.EXPENSE, null, owner);
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(category));
		when(transactionRepository.existsByCategoryId(11L)).thenReturn(true);

		assertThatThrownBy(() -> categoryService.deleteCategory("owner@example.com", 11L))
				.isInstanceOfSatisfying(CategoryInUseException.class, exception -> {
					assertThat(exception.reason()).isEqualTo(CategoryInUseException.Reason.DELETE);
					assertThat(exception.getMessage()).isEqualTo(CategoryInUseException.DELETE_MESSAGE);
				});

		verify(categoryRepository, never()).delete(any());
		verify(categoryRepository, never()).flush();
		verify(transactionRepository, never()).delete(any(Transaction.class));
	}

	@Test
	void adminCannotDeleteAnotherUsersCategory() {
		User admin = user(9L, Role.ADMIN, "admin@example.com");
		when(userRepository.findByEmailForUpdate("admin@example.com")).thenReturn(Optional.of(admin));
		when(categoryRepository.findOwnedByIdForUpdate(5L, 9L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> categoryService.deleteCategory("admin@example.com", 5L))
				.isInstanceOf(CategoryNotFoundException.class);

		verify(categoryRepository).findOwnedByIdForUpdate(5L, 9L);
		verify(categoryRepository, never()).delete(any());
		verify(categoryRepository, never()).deleteById(any());
		verify(categoryRepository, never()).findById(any());
	}

	@Test
	void deleteAndFlushIntegrityFailuresPropagateWithoutFurtherWork() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category category = savedCategory(11L, "Groceries", TransactionType.EXPENSE, null, owner);
		DataIntegrityViolationException deleteFailure = new DataIntegrityViolationException("delete failed");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(category));
		when(transactionRepository.existsByCategoryId(11L)).thenReturn(false);
		doThrow(deleteFailure).when(categoryRepository).delete(category);

		assertThatThrownBy(() -> categoryService.deleteCategory("owner@example.com", 11L)).isSameAs(deleteFailure);
		verify(categoryRepository, never()).flush();

		DataIntegrityViolationException flushFailure = new DataIntegrityViolationException("flush failed");
		reset(categoryRepository);
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(category));
		doThrow(flushFailure).when(categoryRepository).flush();

		assertThatThrownBy(() -> categoryService.deleteCategory("owner@example.com", 11L)).isSameAs(flushFailure);
		verify(categoryRepository).findOwnedByIdForUpdate(11L, 7L);
		verify(categoryRepository).delete(category);
		verify(categoryRepository).flush();
		verifyNoMoreInteractions(categoryRepository);
	}

	private static Stream<Arguments> unrelatedIntegrityViolations() {
		return Stream.of(
				Arguments.of(integrity(ConstraintKind.UNIQUE, "uk_users_email",
						new SQLException("unique", "23505", 23505))),
				Arguments.of(integrity(ConstraintKind.FOREIGN_KEY, "fk_transactions_category",
						new SQLException("Cannot delete or update a parent row", "23000", 1452))),
				Arguments.of(new DataIntegrityViolationException("unknown integrity failure")));
	}

	private static DataIntegrityViolationException categoryUniqueViolation() {
		SQLException sqlException = new SQLException(
				"Duplicate entry '7-Groceries-EXPENSE' for key 'uk_categories_user_name_type'",
				"23000",
				1062);
		return integrity(ConstraintKind.UNIQUE, "uk_categories_user_name_type", sqlException);
	}

	private static DataIntegrityViolationException integrity(ConstraintKind kind, String constraintName,
			SQLException sqlException) {
		return new DataIntegrityViolationException(
				"could not execute statement",
				new ConstraintViolationException("could not execute statement", sqlException, kind, constraintName));
	}

	private static User user(Long id, Role role, String email) {
		User user = new User("Owner", email, "secret", role);
		user.setId(id);
		return user;
	}

	private static Category savedCategory(Long id, String name, TransactionType type, String description, User owner) {
		Category category = new Category(name, type, description, owner);
		category.setId(id);
		category.setCreatedAt(CREATED_AT);
		category.setUpdatedAt(UPDATED_AT);
		return category;
	}

	private enum MissingOwnerCall {
		CREATE {
			@Override
			void invoke(CategoryService service) {
				service.createCategory("missing@example.com",
						new CategoryCreateRequest("Groceries", TransactionType.EXPENSE, null));
			}
		},
		LIST {
			@Override
			void invoke(CategoryService service) {
				service.getCategories("missing@example.com", null);
			}
		},
		GET {
			@Override
			void invoke(CategoryService service) {
				service.getCategoryById("missing@example.com", 1L);
			}
		};

		abstract void invoke(CategoryService service);
	}

}
