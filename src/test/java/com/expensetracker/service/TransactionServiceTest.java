package com.expensetracker.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.dto.request.TransactionRequest;
import com.expensetracker.dto.response.TransactionPageResponse;
import com.expensetracker.dto.response.TransactionResponse;
import com.expensetracker.entity.Category;
import com.expensetracker.entity.Role;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;
import com.expensetracker.exception.CategoryNotFoundException;
import com.expensetracker.exception.InvalidTransactionFilterException;
import com.expensetracker.exception.InvalidTransactionIdException;
import com.expensetracker.exception.InvalidTransactionRequestException;
import com.expensetracker.exception.TransactionNotFoundException;
import com.expensetracker.exception.TransactionTypeMismatchException;
import com.expensetracker.repository.CategoryRepository;
import com.expensetracker.repository.TransactionRepository;
import com.expensetracker.repository.UserRepository;

import jakarta.validation.Validation;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC);
	private static final LocalDate TX_DATE = LocalDate.of(2026, 12, 16);
	private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 16, 10, 0);
	private static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 12, 16, 10, 5);

	@Mock
	private TransactionRepository transactionRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private CategoryRepository categoryRepository;

	private TransactionService transactionService;

	@BeforeEach
	void setUp() {
		transactionService = new TransactionService(transactionRepository, userRepository, categoryRepository,
				Validation.buildDefaultValidatorFactory().getValidator(), CLOCK);
	}

	@Test
	void u01ThroughU10AndU33_validCreateAssignsOwnerCategoryAndPersistedFields() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		stubCreate(owner, food);

		TransactionResponse response = transactionService.createTransaction("  Owner@Example.com ",
				request(new BigDecimal("250.50"), TransactionType.EXPENSE, "  Lunch  ", TX_DATE, 11L));

		ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
		verify(transactionRepository).saveAndFlush(captor.capture());
		Transaction persisted = captor.getValue();
		assertThat(persisted.getUser()).isSameAs(owner);
		assertThat(persisted.getCategory()).isSameAs(food);
		assertThat(persisted.getAmount()).isEqualByComparingTo("250.50");
		assertThat(persisted.getDescription()).isEqualTo("Lunch");
		assertThat(response.id()).isEqualTo(41L);
		assertThat(response.amount()).isEqualByComparingTo("250.50");
		assertThat(response.type()).isEqualTo(TransactionType.EXPENSE);
		assertThat(response.description()).isEqualTo("Lunch");
		assertThat(response.transactionDate()).isEqualTo(TX_DATE);
		assertThat(response.categoryId()).isEqualTo(11L);
		assertThat(response.categoryName()).isEqualTo("Food");
		assertThat(response.createdAt()).isEqualTo(CREATED_AT);
		assertThat(response.updatedAt()).isEqualTo(UPDATED_AT);
	}

	@Test
	void u02_validIncomeCreation() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category salary = category(12L, "Salary", TransactionType.INCOME, owner);
		stubCreate(owner, salary);

		TransactionResponse response = transactionService.createTransaction("owner@example.com",
				request(new BigDecimal("1000.00"), TransactionType.INCOME, null, TX_DATE, 12L));

		assertThat(response.type()).isEqualTo(TransactionType.INCOME);
		assertThat(response.categoryName()).isEqualTo("Salary");
		assertThat(response.description()).isNull();
	}

	@ParameterizedTest
	@ValueSource(strings = { "0.01", "9999999999999.99" })
	void u09AndU10_minimumAndMaximumAmountsAreAccepted(String amount) {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		stubCreate(owner, food);

		TransactionResponse response = transactionService.createTransaction("owner@example.com",
				request(new BigDecimal(amount), TransactionType.EXPENSE, null, TX_DATE, 11L));

		assertThat(response.amount()).isEqualByComparingTo(amount);
	}

	@Test
	void u07AndU08_blankAndNullDescriptionsBecomeNull() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		stubCreate(owner, food);

		assertThat(transactionService.createTransaction("owner@example.com",
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, "   ", TX_DATE, 11L)).description()).isNull();
		assertThat(transactionService.createTransaction("owner@example.com",
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 11L)).description()).isNull();
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "0.00", "-1.00", "10000000000000.00", "10.123" })
	void u11ThroughU14_invalidAmountsAreRejectedWithoutPersistence(String amount) {
		assertCreateRejected(request(new BigDecimal(amount), TransactionType.EXPENSE, null, TX_DATE, 11L));
	}

	@Test
	void u15ThroughU21AndU29_missingOrInvalidRequestFieldsAreRejectedWithoutPersistence() {
		assertCreateRejected(request(null, TransactionType.EXPENSE, null, TX_DATE, 11L));
		assertCreateRejected(request(new BigDecimal("10.00"), null, null, TX_DATE, 11L));
		assertCreateRejected(request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, null, 11L));
		assertCreateRejected(request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, LocalDate.of(2026, 12, 22),
				11L));
		assertCreateRejected(request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, LocalDate.of(999, 12, 31),
				11L));
		assertCreateRejected(request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 0L));
		assertCreateRejected(request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, -4L));
		assertCreateRejected(request(new BigDecimal("10.00"), TransactionType.EXPENSE, "a".repeat(501), TX_DATE, 11L));
		verifyNoInteractions(userRepository, categoryRepository, transactionRepository);
	}

	@Test
	void u22AndU23AndU30_missingAndForeignCategoriesAreRejectedIdenticallyWithoutPersistence() {
		User owner = user(7L, Role.USER, "owner@example.com");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.empty());
		when(categoryRepository.findOwnedByIdForUpdate(99L, 7L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> transactionService.createTransaction("owner@example.com",
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 11L)))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage("Category not found");
		assertThatThrownBy(() -> transactionService.createTransaction("owner@example.com",
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 99L)))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage("Category not found");
		verify(transactionRepository, never()).saveAndFlush(any());
		verify(categoryRepository, never()).findById(any());
		verify(categoryRepository, never()).findByIdAndUserId(any(), any());
	}

	@Test
	void u24AndU31_categoryTypeMismatchIsRejectedWithoutPersistence() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(food));

		assertThatThrownBy(() -> transactionService.createTransaction("owner@example.com",
				request(new BigDecimal("10.00"), TransactionType.INCOME, null, TX_DATE, 11L)))
				.isInstanceOf(TransactionTypeMismatchException.class)
				.hasMessage("Transaction type must match category type");
		verify(transactionRepository, never()).saveAndFlush(any());
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "   " })
	void u25_invalidAuthenticatedIdentityIsRejected(String email) {
		when(userRepository.findByEmailForUpdate(email == null ? null : email.trim().toLowerCase()))
				.thenReturn(Optional.empty());

		assertThatThrownBy(() -> transactionService.createTransaction(email,
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 11L)))
				.isInstanceOf(UsernameNotFoundException.class)
				.hasMessage("User not found");
		verify(transactionRepository, never()).saveAndFlush(any());
	}

	@Test
	void u26_unresolvedAuthenticatedOwnerIsRejected() {
		when(userRepository.findByEmailForUpdate("missing@example.com")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> transactionService.createTransaction("missing@example.com",
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 11L)))
				.isInstanceOf(UsernameNotFoundException.class)
				.hasMessage("User not found");
		verifyNoInteractions(categoryRepository, transactionRepository);
	}

	@Test
	void u27AndU28AndU34AndU35_ownerLockPrecedesCategoryLockAndPersistence() {
		User owner = user(7L, Role.ADMIN, "admin@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		stubCreate(owner, food);

		transactionService.createTransaction("admin@example.com",
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 11L));

		InOrder order = inOrder(userRepository, categoryRepository, transactionRepository);
		order.verify(userRepository).findByEmailForUpdate("admin@example.com");
		order.verify(categoryRepository).findOwnedByIdForUpdate(11L, 7L);
		order.verify(transactionRepository).saveAndFlush(any(Transaction.class));
		verify(categoryRepository, never()).findById(any());
		verify(categoryRepository, never()).findByIdAndUserId(any(), any());
		verify(categoryRepository, never()).save(any());
		verify(userRepository, never()).save(any());
		verify(userRepository, never()).findByEmail(any());
	}

	@Test
	void u32_persistenceExceptionIsPropagated() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(food));
		DataIntegrityViolationException failure = new DataIntegrityViolationException("persist failed");
		when(transactionRepository.saveAndFlush(any(Transaction.class))).thenThrow(failure);

		assertThatThrownBy(() -> transactionService.createTransaction("owner@example.com",
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 11L)))
				.isSameAs(failure);
	}

	@Test
	void u36AndU41AndU42AndU43AndU44_ownedRetrievalUsesOwnerScopedQueryAndCurrentCategoryName() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category food = category(11L, "Groceries", TransactionType.EXPENSE, owner);
		Transaction stored = storedTransaction(41L, owner, food, TransactionType.EXPENSE, "25.50", "Lunch");
		when(userRepository.findByEmail("owner@example.com")).thenReturn(Optional.of(owner));
		when(transactionRepository.findByIdAndUserId(41L, 7L)).thenReturn(Optional.of(stored));

		TransactionResponse response = transactionService.getTransaction("  Owner@Example.com ", 41L);

		assertThat(response.id()).isEqualTo(41L);
		assertThat(response.categoryName()).isEqualTo("Groceries");
		assertThat(response.categoryId()).isEqualTo(11L);
		verify(transactionRepository).findByIdAndUserId(41L, 7L);
		verify(transactionRepository, never()).findById(any());
		verify(userRepository, never()).findByEmailForUpdate(any());
		verify(categoryRepository, never()).findOwnedByIdForUpdate(any(), any());
		verify(transactionRepository, never()).findOwnedByIdForUpdate(any(), any());
	}

	@Test
	void u37AndU38_missingAndForeignTransactionsAreRejectedIdentically() {
		User owner = user(7L, Role.USER, "owner@example.com");
		when(userRepository.findByEmail("owner@example.com")).thenReturn(Optional.of(owner));
		when(transactionRepository.findByIdAndUserId(41L, 7L)).thenReturn(Optional.empty());
		when(transactionRepository.findByIdAndUserId(99L, 7L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> transactionService.getTransaction("owner@example.com", 41L))
				.isInstanceOf(TransactionNotFoundException.class)
				.hasMessage("Transaction not found");
		assertThatThrownBy(() -> transactionService.getTransaction("owner@example.com", 99L))
				.isInstanceOf(TransactionNotFoundException.class)
				.hasMessage("Transaction not found");
		verify(transactionRepository, never()).findById(any());
	}

	@ParameterizedTest
	@ValueSource(longs = { 0L, -3L })
	void u39AndU40_nullAndNonpositiveTransactionIdsAreRejected(long transactionId) {
		assertThatThrownBy(() -> transactionService.getTransaction("owner@example.com", transactionId))
				.isInstanceOf(InvalidTransactionIdException.class);
		assertThatThrownBy(() -> transactionService.getTransaction("owner@example.com", null))
				.isInstanceOf(InvalidTransactionIdException.class);
		verifyNoInteractions(userRepository, transactionRepository);
	}

	@Test
	void u45ThroughU50AndU53_defaultAndExplicitFiltersUseApprovedPageable() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		Transaction stored = storedTransaction(41L, owner, food, TransactionType.EXPENSE, "25.50", "Lunch");
		when(userRepository.findByEmail("owner@example.com")).thenReturn(Optional.of(owner));
		when(transactionRepository.findAll(anySpecification(), any(Pageable.class)))
				.thenReturn(new PageImpl<>(List.of(stored), PageRequest.of(0, 20), 1));

		TransactionPageResponse defaults = transactionService.getTransactions("owner@example.com",
				new TransactionFilter(null, null, null, null, null, null, null, null));
		assertThat(defaults.page()).isZero();
		assertThat(defaults.size()).isEqualTo(20);
		assertThat(defaults.content()).hasSize(1);

		ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
		verify(transactionRepository).findAll(anySpecification(), pageableCaptor.capture());
		assertThat(pageableCaptor.getValue().getSort()).isEqualTo(
				Sort.by(Sort.Direction.DESC, "transactionDate").and(Sort.by(Sort.Direction.DESC, "id")));

		TransactionFilter explicit = new TransactionFilter(1, 10, TransactionType.EXPENSE, 11L,
				LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), "amount", "ASC");
		when(transactionRepository.findAll(anySpecification(), any(Pageable.class)))
				.thenReturn(new PageImpl<>(List.of(stored), PageRequest.of(1, 10), 11));
		TransactionPageResponse page = transactionService.getTransactions("owner@example.com", explicit);
		assertThat(page.page()).isEqualTo(1);
		assertThat(page.size()).isEqualTo(10);
		assertThat(page.totalElements()).isEqualTo(11);
	}

	@Test
	void u51AndU52AndU62_invalidFiltersAreRejectedBeforeQueries() {
		assertThatThrownBy(() -> transactionService.getTransactions("owner@example.com",
				new TransactionFilter(-1, 20, null, null, null, null, "transactionDate", "DESC")))
				.isInstanceOf(InvalidTransactionFilterException.class);
		assertThatThrownBy(() -> transactionService.getTransactions("owner@example.com",
				new TransactionFilter(0, 20, null, null, null, null, "category.name", "DESC")))
				.isInstanceOf(InvalidTransactionFilterException.class);
		assertThatThrownBy(() -> transactionService.getTransactions("owner@example.com",
				new TransactionFilter(0, 20, null, null, null, null, "updatedAt", "DESC")))
				.isInstanceOf(InvalidTransactionFilterException.class);
		verifyNoInteractions(userRepository, transactionRepository, categoryRepository);
	}

	@Test
	void u54_nonIdPrimarySortAlwaysAppendsIdDescending() {
		stubListPage();

		transactionService.getTransactions("owner@example.com",
				new TransactionFilter(0, 20, null, null, null, null, "amount", "ASC"));
		transactionService.getTransactions("owner@example.com",
				new TransactionFilter(0, 20, null, null, null, null, "amount", "DESC"));
		transactionService.getTransactions("owner@example.com",
				new TransactionFilter(0, 20, null, null, null, null, "createdAt", "ASC"));

		ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
		verify(transactionRepository, times(3)).findAll(anySpecification(), pageableCaptor.capture());
		assertThat(pageableCaptor.getAllValues().get(0).getSort())
				.isEqualTo(Sort.by(Sort.Direction.ASC, "amount").and(Sort.by(Sort.Direction.DESC, "id")));
		assertThat(pageableCaptor.getAllValues().get(1).getSort())
				.isEqualTo(Sort.by(Sort.Direction.DESC, "amount").and(Sort.by(Sort.Direction.DESC, "id")));
		assertThat(pageableCaptor.getAllValues().get(2).getSort())
				.isEqualTo(Sort.by(Sort.Direction.ASC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
	}

	@Test
	void u55_directIdAscendingUsesOnlyIdAscending() {
		stubListPage();

		transactionService.getTransactions("owner@example.com",
				new TransactionFilter(0, 20, null, null, null, null, "id", "ASC"));
		transactionService.getTransactions("owner@example.com",
				new TransactionFilter(0, 20, null, null, null, null, "id", "DESC"));

		ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
		verify(transactionRepository, times(2)).findAll(anySpecification(), pageableCaptor.capture());
		assertThat(pageableCaptor.getAllValues().get(0).getSort()).isEqualTo(Sort.by(Sort.Direction.ASC, "id"));
		assertThat(pageableCaptor.getAllValues().get(1).getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "id"));
	}

	@Test
	void u56ThroughU61_emptyAndOutOfRangePagesPreserveMetadataWithoutWriteLocks() {
		User owner = user(7L, Role.USER, "owner@example.com");
		when(userRepository.findByEmail("owner@example.com")).thenReturn(Optional.of(owner));
		when(transactionRepository.findAll(anySpecification(), any(Pageable.class)))
				.thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

		TransactionPageResponse empty = transactionService.getTransactions("owner@example.com",
				TransactionFilter.defaults());
		assertThat(empty.content()).isEmpty();
		assertThat(empty.totalElements()).isZero();
		assertThat(empty.first()).isTrue();
		assertThat(empty.last()).isTrue();

		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		Transaction stored = storedTransaction(41L, owner, food, TransactionType.EXPENSE, "25.50", "Lunch");
		when(transactionRepository.findAll(anySpecification(), any(Pageable.class)))
				.thenReturn(new PageImpl<>(List.of(), PageRequest.of(9, 2), 5))
				.thenReturn(new PageImpl<>(List.of(stored), PageRequest.of(0, 20), 1));

		TransactionPageResponse missing = transactionService.getTransactions("owner@example.com",
				new TransactionFilter(9, 2, null, null, null, null, null, null));
		assertThat(missing.content()).isEmpty();
		assertThat(missing.page()).isEqualTo(9);
		assertThat(missing.totalElements()).isEqualTo(5);
		assertThat(missing.totalPages()).isEqualTo(3);

		TransactionPageResponse mapped = transactionService.getTransactions("owner@example.com",
				TransactionFilter.defaults());
		assertThat(mapped.content()).extracting(TransactionResponse::id).containsExactly(41L);
		assertThat(mapped.content().get(0).categoryName()).isEqualTo("Food");
		verify(userRepository, never()).findByEmailForUpdate(any());
		verify(transactionRepository, never()).findAll();
		verify(transactionRepository, never()).findById(any());
		verify(transactionRepository, never()).saveAndFlush(any());
	}

	@Test
	void updateU01ThroughU16_validReplacementPreservesIdentityAndMapsUpdatedValues() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		Category travel = category(20L, "Travel", TransactionType.EXPENSE, owner);
		Category salary = category(30L, "Salary", TransactionType.INCOME, owner);
		Transaction stored = storedTransaction(41L, owner, food, TransactionType.EXPENSE, "25.50", "Lunch");
		stubUpdate(owner, stored, food);

		TransactionResponse sameCategory = transactionService.updateTransaction("  Owner@Example.com ", 41L,
				request(new BigDecimal("0.01"), TransactionType.EXPENSE, "  Dinner  ", LocalDate.of(2026, 12, 18), 11L));

		assertThat(sameCategory.id()).isEqualTo(41L);
		assertThat(sameCategory.amount()).isEqualByComparingTo("0.01");
		assertThat(sameCategory.description()).isEqualTo("Dinner");
		assertThat(sameCategory.transactionDate()).isEqualTo(LocalDate.of(2026, 12, 18));
		assertThat(sameCategory.categoryId()).isEqualTo(11L);
		assertThat(stored.getUser()).isSameAs(owner);
		assertThat(stored.getCreatedAt()).isEqualTo(CREATED_AT);
		verify(categoryRepository, times(1)).findOwnedByIdForUpdate(11L, 7L);

		when(categoryRepository.findOwnedByIdForUpdate(20L, 7L)).thenReturn(Optional.of(travel));
		TransactionResponse moved = transactionService.updateTransaction("owner@example.com", 41L,
				request(new BigDecimal("9999999999999.99"), TransactionType.EXPENSE, null, TX_DATE, 20L));
		assertThat(moved.categoryId()).isEqualTo(20L);
		assertThat(moved.categoryName()).isEqualTo("Travel");
		assertThat(moved.description()).isNull();
		assertThat(moved.amount()).isEqualByComparingTo("9999999999999.99");

		when(categoryRepository.findOwnedByIdForUpdate(30L, 7L)).thenReturn(Optional.of(salary));
		TransactionResponse income = transactionService.updateTransaction("owner@example.com", 41L,
				request(new BigDecimal("1000.00"), TransactionType.INCOME, "   ", TX_DATE, 30L));
		assertThat(income.type()).isEqualTo(TransactionType.INCOME);
		assertThat(income.categoryName()).isEqualTo("Salary");
		assertThat(income.description()).isNull();
		assertThat(stored.getId()).isEqualTo(41L);
		assertThat(stored.getUser()).isSameAs(owner);
		assertThat(stored.getCreatedAt()).isEqualTo(CREATED_AT);
	}

	@ParameterizedTest
	@ValueSource(longs = { 0L, -8L })
	void updateU17ThroughU19_invalidTransactionIdsAreRejected(long transactionId) {
		assertThatThrownBy(() -> transactionService.updateTransaction("owner@example.com", transactionId,
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 11L)))
				.isInstanceOf(InvalidTransactionIdException.class);
		assertThatThrownBy(() -> transactionService.updateTransaction("owner@example.com", null,
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 11L)))
				.isInstanceOf(InvalidTransactionIdException.class);
		verifyNoInteractions(userRepository, transactionRepository, categoryRepository);
	}

	@Test
	void updateU20U21AndU33_missingForeignAndAdminCrossOwnerUpdatesAreRejected() {
		User owner = user(7L, Role.USER, "owner@example.com");
		User admin = user(9L, Role.ADMIN, "admin@example.com");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(userRepository.findByEmailForUpdate("admin@example.com")).thenReturn(Optional.of(admin));
		when(transactionRepository.findOwnedByIdForUpdate(41L, 7L)).thenReturn(Optional.empty());
		when(transactionRepository.findOwnedByIdForUpdate(99L, 7L)).thenReturn(Optional.empty());
		when(transactionRepository.findOwnedByIdForUpdate(41L, 9L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> transactionService.updateTransaction("owner@example.com", 41L,
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 11L)))
				.isInstanceOf(TransactionNotFoundException.class)
				.hasMessage("Transaction not found");
		assertThatThrownBy(() -> transactionService.updateTransaction("owner@example.com", 99L,
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 11L)))
				.isInstanceOf(TransactionNotFoundException.class)
				.hasMessage("Transaction not found");
		assertThatThrownBy(() -> transactionService.updateTransaction("admin@example.com", 41L,
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 11L)))
				.isInstanceOf(TransactionNotFoundException.class);
		verify(transactionRepository, never()).saveAndFlush(any());
		verify(transactionRepository, never()).findById(any());
	}

	@Test
	void updateU22ThroughU25AndU34_destinationAndCorruptionFailuresLeaveFieldsUnchanged() {
		User owner = user(7L, Role.USER, "owner@example.com");
		User other = user(8L, Role.USER, "other@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		Category foreign = category(99L, "Rent", TransactionType.EXPENSE, other);
		Transaction stored = storedTransaction(41L, owner, food, TransactionType.EXPENSE, "25.50", "Lunch");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(transactionRepository.findOwnedByIdForUpdate(41L, 7L)).thenReturn(Optional.of(stored));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(food));
		when(categoryRepository.findOwnedByIdForUpdate(12L, 7L)).thenReturn(Optional.empty());
		when(categoryRepository.findOwnedByIdForUpdate(99L, 7L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> transactionService.updateTransaction("owner@example.com", 41L,
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 12L)))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage("Category not found");
		assertThatThrownBy(() -> transactionService.updateTransaction("owner@example.com", 41L,
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 99L)))
				.isInstanceOf(CategoryNotFoundException.class)
				.hasMessage("Category not found");
		assertThatThrownBy(() -> transactionService.updateTransaction("owner@example.com", 41L,
				request(new BigDecimal("10.00"), TransactionType.INCOME, null, TX_DATE, 11L)))
				.isInstanceOf(TransactionTypeMismatchException.class)
				.hasMessage("Transaction type must match category type");

		stored.setCategory(foreign);
		assertThatThrownBy(() -> transactionService.updateTransaction("owner@example.com", 41L,
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, "Changed", TX_DATE, 11L)))
				.isInstanceOf(TransactionNotFoundException.class)
				.hasMessage("Transaction not found");

		assertThat(stored.getAmount()).isEqualByComparingTo("25.50");
		assertThat(stored.getType()).isEqualTo(TransactionType.EXPENSE);
		assertThat(stored.getDescription()).isEqualTo("Lunch");
		assertThat(stored.getTransactionDate()).isEqualTo(TX_DATE);
		verify(transactionRepository, never()).saveAndFlush(any());
	}

	@Test
	void updateU26ThroughU31_invalidReplacementRequestsAreRejectedBeforeLocks() {
		assertUpdateRejected(request(new BigDecimal("0.00"), TransactionType.EXPENSE, null, TX_DATE, 11L));
		assertUpdateRejected(request(new BigDecimal("10.123"), TransactionType.EXPENSE, null, TX_DATE, 11L));
		assertUpdateRejected(request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, LocalDate.of(2026, 12, 22),
				11L));
		assertUpdateRejected(request(null, TransactionType.EXPENSE, null, TX_DATE, 11L));
		assertUpdateRejected(request(new BigDecimal("10.00"), null, null, TX_DATE, 11L));
		assertUpdateRejected(request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, null, 11L));
		assertUpdateRejected(request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 0L));
		assertUpdateRejected(request(new BigDecimal("10.00"), TransactionType.EXPENSE, "a".repeat(501), TX_DATE, 11L));
		verifyNoInteractions(userRepository, transactionRepository, categoryRepository);
	}

	@Test
	void updateU32_unresolvedOwnerIsRejected() {
		when(userRepository.findByEmailForUpdate("missing@example.com")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> transactionService.updateTransaction("missing@example.com", 41L,
				request(new BigDecimal("10.00"), TransactionType.EXPENSE, null, TX_DATE, 11L)))
				.isInstanceOf(UsernameNotFoundException.class)
				.hasMessage("User not found");
		verify(transactionRepository, never()).findOwnedByIdForUpdate(any(), any());
		verify(transactionRepository, never()).saveAndFlush(any());
	}

	@Test
	void updateU35_persistenceExceptionPropagates() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		Transaction stored = storedTransaction(41L, owner, food, TransactionType.EXPENSE, "25.50", "Lunch");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(transactionRepository.findOwnedByIdForUpdate(41L, 7L)).thenReturn(Optional.of(stored));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(food));
		DataIntegrityViolationException failure = new DataIntegrityViolationException("update failed");
		when(transactionRepository.saveAndFlush(any(Transaction.class))).thenThrow(failure);

		assertThatThrownBy(() -> transactionService.updateTransaction("owner@example.com", 41L,
				request(new BigDecimal("11.00"), TransactionType.EXPENSE, null, TX_DATE, 11L)))
				.isSameAs(failure);
	}

	@Test
	void updateU36ThroughU43_forwardReassignmentLocksAscendingCategoryOrderBeforePersistence() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		Category travel = category(20L, "Travel", TransactionType.EXPENSE, owner);
		Transaction stored = storedTransaction(41L, owner, food, TransactionType.EXPENSE, "25.50", "Lunch");
		stubUpdate(owner, stored, food);
		when(categoryRepository.findOwnedByIdForUpdate(20L, 7L)).thenReturn(Optional.of(travel));

		transactionService.updateTransaction("owner@example.com", 41L,
				request(new BigDecimal("12.00"), TransactionType.EXPENSE, null, TX_DATE, 20L));

		InOrder ascending = inOrder(userRepository, transactionRepository, categoryRepository);
		ascending.verify(userRepository).findByEmailForUpdate("owner@example.com");
		ascending.verify(transactionRepository).findOwnedByIdForUpdate(41L, 7L);
		ascending.verify(categoryRepository).findOwnedByIdForUpdate(11L, 7L);
		ascending.verify(categoryRepository).findOwnedByIdForUpdate(20L, 7L);
		ascending.verify(transactionRepository).saveAndFlush(stored);
		assertThat(stored.getCategory()).isSameAs(travel);
		assertThat(stored.getCategory().getId()).isEqualTo(20L);

		verify(transactionRepository, never()).findById(any());
		verify(transactionRepository, never()).findByIdAndUserId(any(), any());
		verify(categoryRepository, never()).findById(any());
		verify(categoryRepository, never()).save(any());
		verify(userRepository, never()).save(any());
		verify(userRepository, never()).findByEmail(any());
	}

	@Test
	void updateU36ThroughU43_reverseReassignmentLocksAscendingCategoryOrderBeforePersistence() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		Category travel = category(20L, "Travel", TransactionType.EXPENSE, owner);
		Transaction stored = storedTransaction(41L, owner, travel, TransactionType.EXPENSE, "25.50", "Lunch");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(transactionRepository.findOwnedByIdForUpdate(41L, 7L)).thenReturn(Optional.of(stored));
		when(categoryRepository.findOwnedByIdForUpdate(11L, 7L)).thenReturn(Optional.of(food));
		when(categoryRepository.findOwnedByIdForUpdate(20L, 7L)).thenReturn(Optional.of(travel));
		when(transactionRepository.saveAndFlush(stored)).thenReturn(stored);

		transactionService.updateTransaction("owner@example.com", 41L,
				request(new BigDecimal("13.00"), TransactionType.EXPENSE, null, TX_DATE, 11L));

		InOrder reverse = inOrder(userRepository, transactionRepository, categoryRepository);
		reverse.verify(userRepository).findByEmailForUpdate("owner@example.com");
		reverse.verify(transactionRepository).findOwnedByIdForUpdate(41L, 7L);
		reverse.verify(categoryRepository).findOwnedByIdForUpdate(11L, 7L);
		reverse.verify(categoryRepository).findOwnedByIdForUpdate(20L, 7L);
		reverse.verify(transactionRepository).saveAndFlush(stored);
		assertThat(stored.getCategory()).isSameAs(food);
		assertThat(stored.getCategory().getId()).isEqualTo(11L);

		verify(transactionRepository, never()).findById(any());
		verify(transactionRepository, never()).findByIdAndUserId(any(), any());
		verify(categoryRepository, never()).findById(any());
		verify(categoryRepository, never()).save(any());
		verify(userRepository, never()).save(any());
		verify(userRepository, never()).findByEmail(any());
	}

	@Test
	void updateRejectsCorruptedExistingCategoryBeforeCategoryLocks() {
		User owner = user(7L, Role.USER, "owner@example.com");
		User other = user(8L, Role.USER, "other@example.com");
		Category foreign = category(99L, "Rent", TransactionType.EXPENSE, other);
		Transaction stored = storedTransaction(41L, owner, foreign, TransactionType.EXPENSE, "25.50", "Lunch");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(transactionRepository.findOwnedByIdForUpdate(41L, 7L)).thenReturn(Optional.of(stored));

		assertThatThrownBy(() -> transactionService.updateTransaction("owner@example.com", 41L,
				request(new BigDecimal("99.00"), TransactionType.EXPENSE, "Changed", TX_DATE, 11L)))
				.isInstanceOf(TransactionNotFoundException.class)
				.hasMessage("Transaction not found");
		assertThat(stored.getAmount()).isEqualByComparingTo("25.50");
		assertThat(stored.getDescription()).isEqualTo("Lunch");
		assertThat(stored.getCategory()).isSameAs(foreign);
		verify(categoryRepository, never()).findOwnedByIdForUpdate(any(), any());
		verify(transactionRepository, never()).saveAndFlush(any());
	}

	@Test
	void deleteD01ThroughD04AndD13ThroughD16_ownedDeleteLocksThenDeletesAndFlushes() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		Transaction stored = storedTransaction(41L, owner, food, TransactionType.EXPENSE, "25.50", "Lunch");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(transactionRepository.findOwnedByIdForUpdate(41L, 7L)).thenReturn(Optional.of(stored));
		when(categoryRepository.findByIdAndUserId(11L, 7L)).thenReturn(Optional.of(food));

		transactionService.deleteTransaction("  Owner@Example.com ", 41L);

		InOrder order = inOrder(userRepository, transactionRepository, categoryRepository);
		order.verify(userRepository).findByEmailForUpdate("owner@example.com");
		order.verify(transactionRepository).findOwnedByIdForUpdate(41L, 7L);
		order.verify(categoryRepository).findByIdAndUserId(11L, 7L);
		order.verify(transactionRepository).delete(stored);
		order.verify(transactionRepository).flush();
		verify(categoryRepository, never()).findOwnedByIdForUpdate(any(), any());
		verify(categoryRepository, never()).delete(any());
		verify(userRepository, never()).delete(any());
		verify(transactionRepository, never()).findById(any());
		verify(transactionRepository, never()).deleteById(any());
	}

	@Test
	void deleteD05D06AndD12_missingForeignAndAdminDeletesAreRejected() {
		User owner = user(7L, Role.USER, "owner@example.com");
		User admin = user(9L, Role.ADMIN, "admin@example.com");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(userRepository.findByEmailForUpdate("admin@example.com")).thenReturn(Optional.of(admin));
		when(transactionRepository.findOwnedByIdForUpdate(41L, 7L)).thenReturn(Optional.empty());
		when(transactionRepository.findOwnedByIdForUpdate(41L, 9L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> transactionService.deleteTransaction("owner@example.com", 41L))
				.isInstanceOf(TransactionNotFoundException.class)
				.hasMessage("Transaction not found");
		assertThatThrownBy(() -> transactionService.deleteTransaction("admin@example.com", 41L))
				.isInstanceOf(TransactionNotFoundException.class);
		verify(transactionRepository, never()).delete(any(Transaction.class));
		verify(transactionRepository, never()).flush();
	}

	@ParameterizedTest
	@ValueSource(longs = { 0L, -2L })
	void deleteD07ThroughD09_invalidTransactionIdsAreRejected(long transactionId) {
		assertThatThrownBy(() -> transactionService.deleteTransaction("owner@example.com", transactionId))
				.isInstanceOf(InvalidTransactionIdException.class);
		assertThatThrownBy(() -> transactionService.deleteTransaction("owner@example.com", null))
				.isInstanceOf(InvalidTransactionIdException.class);
		verifyNoInteractions(userRepository, transactionRepository, categoryRepository);
	}

	@Test
	void deleteD10_unresolvedOwnerIsRejected() {
		when(userRepository.findByEmailForUpdate("missing@example.com")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> transactionService.deleteTransaction("missing@example.com", 41L))
				.isInstanceOf(UsernameNotFoundException.class)
				.hasMessage("User not found");
		verify(transactionRepository, never()).delete(any(Transaction.class));
	}

	@Test
	void deleteD11_corruptedCrossOwnerCategoryAssociationIsRejected() {
		User owner = user(7L, Role.USER, "owner@example.com");
		User other = user(8L, Role.USER, "other@example.com");
		Category foreign = category(99L, "Rent", TransactionType.EXPENSE, other);
		Transaction stored = storedTransaction(41L, owner, foreign, TransactionType.EXPENSE, "25.50", "Lunch");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(transactionRepository.findOwnedByIdForUpdate(41L, 7L)).thenReturn(Optional.of(stored));
		when(categoryRepository.findByIdAndUserId(99L, 7L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> transactionService.deleteTransaction("owner@example.com", 41L))
				.isInstanceOf(TransactionNotFoundException.class)
				.hasMessage("Transaction not found");
		verify(transactionRepository, never()).delete(any(Transaction.class));
		verify(categoryRepository, never()).findOwnedByIdForUpdate(any(), any());
	}

	@Test
	void deleteD17AndD18_deleteAndFlushFailuresPropagate() {
		User owner = user(7L, Role.USER, "owner@example.com");
		Category food = category(11L, "Food", TransactionType.EXPENSE, owner);
		Transaction stored = storedTransaction(41L, owner, food, TransactionType.EXPENSE, "25.50", "Lunch");
		when(userRepository.findByEmailForUpdate("owner@example.com")).thenReturn(Optional.of(owner));
		when(transactionRepository.findOwnedByIdForUpdate(41L, 7L)).thenReturn(Optional.of(stored));
		when(categoryRepository.findByIdAndUserId(11L, 7L)).thenReturn(Optional.of(food));
		RuntimeException deleteFailure = new RuntimeException("delete failed");
		doThrow(deleteFailure).when(transactionRepository).delete(stored);

		assertThatThrownBy(() -> transactionService.deleteTransaction("owner@example.com", 41L)).isSameAs(deleteFailure);

		RuntimeException flushFailure = new RuntimeException("flush failed");
		org.mockito.Mockito.reset(transactionRepository);
		when(transactionRepository.findOwnedByIdForUpdate(41L, 7L)).thenReturn(Optional.of(stored));
		doThrow(flushFailure).when(transactionRepository).flush();
		assertThatThrownBy(() -> transactionService.deleteTransaction("owner@example.com", 41L)).isSameAs(flushFailure);
	}

	private void stubCreate(User owner, Category category) {
		when(userRepository.findByEmailForUpdate(owner.getEmail())).thenReturn(Optional.of(owner));
		when(categoryRepository.findOwnedByIdForUpdate(category.getId(), owner.getId())).thenReturn(Optional.of(category));
		when(transactionRepository.saveAndFlush(any(Transaction.class))).thenAnswer(invocation -> {
			Transaction transaction = invocation.getArgument(0);
			transaction.setId(41L);
			transaction.setCreatedAt(CREATED_AT);
			transaction.setUpdatedAt(UPDATED_AT);
			return transaction;
		});
	}

	private void stubListPage() {
		User owner = user(7L, Role.USER, "owner@example.com");
		when(userRepository.findByEmail("owner@example.com")).thenReturn(Optional.of(owner));
		when(transactionRepository.findAll(anySpecification(), any(Pageable.class)))
				.thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));
	}

	private void stubUpdate(User owner, Transaction stored, Category category) {
		when(userRepository.findByEmailForUpdate(owner.getEmail())).thenReturn(Optional.of(owner));
		when(transactionRepository.findOwnedByIdForUpdate(stored.getId(), owner.getId())).thenReturn(Optional.of(stored));
		when(categoryRepository.findOwnedByIdForUpdate(category.getId(), owner.getId())).thenReturn(Optional.of(category));
		when(transactionRepository.saveAndFlush(any(Transaction.class))).thenAnswer(invocation -> invocation.getArgument(0));
	}

	private void assertCreateRejected(TransactionRequest request) {
		assertThatThrownBy(() -> transactionService.createTransaction("owner@example.com", request))
				.isInstanceOf(InvalidTransactionRequestException.class);
		verify(transactionRepository, never()).saveAndFlush(any());
	}

	private void assertUpdateRejected(TransactionRequest request) {
		assertThatThrownBy(() -> transactionService.updateTransaction("owner@example.com", 41L, request))
				.isInstanceOf(InvalidTransactionRequestException.class);
		verify(transactionRepository, never()).saveAndFlush(any());
	}

	@SuppressWarnings("unchecked")
	private static Specification<Transaction> anySpecification() {
		return any(Specification.class);
	}

	private static TransactionRequest request(BigDecimal amount, TransactionType type, String description,
			LocalDate date, Long categoryId) {
		return new TransactionRequest(amount, type, description, date, categoryId);
	}

	private static User user(Long id, Role role, String email) {
		User user = new User("Owner", email, "secret", role);
		user.setId(id);
		return user;
	}

	private static Category category(Long id, String name, TransactionType type, User owner) {
		Category category = new Category(name, type, owner);
		category.setId(id);
		return category;
	}

	private static Transaction storedTransaction(Long id, User owner, Category category, TransactionType type,
			String amount, String description) {
		Transaction transaction = new Transaction(new BigDecimal(amount), type, TX_DATE, owner, category);
		transaction.setId(id);
		transaction.setDescription(description);
		transaction.setCreatedAt(CREATED_AT);
		transaction.setUpdatedAt(UPDATED_AT);
		return transaction;
	}

}
