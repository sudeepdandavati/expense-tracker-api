package com.expensetracker.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

import org.springframework.data.domain.Page;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.dto.request.TransactionRequest;
import com.expensetracker.dto.response.TransactionPageResponse;
import com.expensetracker.dto.response.TransactionResponse;
import com.expensetracker.entity.Category;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.User;
import com.expensetracker.exception.CategoryNotFoundException;
import com.expensetracker.exception.InvalidTransactionFilterException;
import com.expensetracker.exception.InvalidTransactionIdException;
import com.expensetracker.exception.InvalidTransactionRequestException;
import com.expensetracker.exception.TransactionNotFoundException;
import com.expensetracker.exception.TransactionTypeMismatchException;
import com.expensetracker.mapper.TransactionMapper;
import com.expensetracker.repository.CategoryRepository;
import com.expensetracker.repository.TransactionPageRequests;
import com.expensetracker.repository.TransactionRepository;
import com.expensetracker.repository.TransactionSpecifications;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.util.EmailNormalizer;
import com.expensetracker.validation.TransactionFilterValidator;
import com.expensetracker.validation.TransactionRequestValidator;

import jakarta.validation.Validator;

/**
 * Ownership-scoped transaction create, retrieve, paginated list, update, and
 * delete operations.
 *
 * <p>The authenticated email is a trusted principal supplied by the future
 * controller from Spring Security. It is not read from the request body.
 * {@link EmailNormalizer} is the only email normalization used here. A missing
 * user raises {@link UsernameNotFoundException} with the message
 * {@code User not found}. ADMIN and USER follow the same owner-scoped queries.
 *
 * <p>Create and update validate the request even when the service is called
 * without a controller. A null {@link TransactionFilter} is rejected, matching
 * {@link TransactionFilterValidator}. Writes use {@code READ_COMMITTED}. Create
 * locks the authenticated owner, then the requested owned category. Update
 * locks the owner, then the owned transaction, then the relevant owned
 * categories in ascending category id order. Delete locks the owner, then the
 * owned transaction, and verifies category ownership without a category write
 * lock. Reads are read-only and do not acquire write locks. This protocol does
 * not claim to eliminate every possible database deadlock.
 * User-facing reads use {@link TransactionRepository#findByIdAndUserId(Long, Long)}
 * and {@link TransactionRepository#findAll(org.springframework.data.jpa.domain.Specification, org.springframework.data.domain.Pageable)}
 * with {@link TransactionSpecifications}. Writes use
 * {@link TransactionRepository#findOwnedByIdForUpdate(Long, Long)}.
 *
 * <p>Direct SQL and incompatible outer transactions can bypass these
 * application guarantees. H2 tests do not prove MySQL concurrency correctness.
 */
@Service
public class TransactionService {

	private static final String USER_NOT_FOUND = "User not found";

	private final TransactionRepository transactionRepository;
	private final UserRepository userRepository;
	private final CategoryRepository categoryRepository;
	private final TransactionRequestValidator requestValidator;

	public TransactionService(TransactionRepository transactionRepository, UserRepository userRepository,
			CategoryRepository categoryRepository, Validator validator, Clock clock) {
		this.transactionRepository = transactionRepository;
		this.userRepository = userRepository;
		this.categoryRepository = categoryRepository;
		this.requestValidator = new TransactionRequestValidator(validator, clock);
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public TransactionResponse createTransaction(String authenticatedEmail, TransactionRequest request) {
		if (request == null) {
			throw new NullPointerException("Transaction request is required");
		}
		List<String> errors = requestValidator.validate(request);
		if (!errors.isEmpty()) {
			throw new InvalidTransactionRequestException(errors);
		}

		User owner = lockOwner(authenticatedEmail);
		Category category = categoryRepository.findOwnedByIdForUpdate(request.categoryId(), owner.getId())
				.orElseThrow(CategoryNotFoundException::new);
		if (category.getUser() == null || !owner.getId().equals(category.getUser().getId())) {
			throw new CategoryNotFoundException();
		}
		if (request.type() != category.getType()) {
			throw new TransactionTypeMismatchException();
		}

		Transaction transaction = new Transaction(request.amount(), request.type(), request.transactionDate(), owner,
				category);
		transaction.setDescription(request.description());
		Transaction saved = transactionRepository.saveAndFlush(transaction);
		return TransactionMapper.toResponse(saved);
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public TransactionResponse updateTransaction(String authenticatedEmail, Long transactionId,
			TransactionRequest request) {
		requireTransactionId(transactionId);
		if (request == null) {
			throw new NullPointerException("Transaction request is required");
		}
		List<String> errors = requestValidator.validate(request);
		if (!errors.isEmpty()) {
			throw new InvalidTransactionRequestException(errors);
		}

		User owner = lockOwner(authenticatedEmail);
		Transaction transaction = transactionRepository.findOwnedByIdForUpdate(transactionId, owner.getId())
				.orElseThrow(TransactionNotFoundException::new);
		Long existingCategoryId = currentCategoryId(transaction);
		if (existingCategoryId == null || !ownedBy(transaction.getCategory(), owner)) {
			throw new TransactionNotFoundException();
		}
		Long destinationCategoryId = request.categoryId();
		Map<Long, Category> lockedCategories = lockOwnedCategories(owner, existingCategoryId, destinationCategoryId);

		Category existingCategory = lockedCategories.get(existingCategoryId);
		if (!ownedBy(existingCategory, owner)) {
			throw new TransactionNotFoundException();
		}
		Category destinationCategory = lockedCategories.get(destinationCategoryId);
		if (!ownedBy(destinationCategory, owner)) {
			throw new CategoryNotFoundException();
		}
		if (request.type() != destinationCategory.getType()) {
			throw new TransactionTypeMismatchException();
		}

		transaction.setAmount(request.amount());
		transaction.setType(request.type());
		transaction.setDescription(request.description());
		transaction.setTransactionDate(request.transactionDate());
		transaction.setCategory(destinationCategory);
		Transaction saved = transactionRepository.saveAndFlush(transaction);
		return TransactionMapper.toResponse(saved);
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public void deleteTransaction(String authenticatedEmail, Long transactionId) {
		requireTransactionId(transactionId);
		User owner = lockOwner(authenticatedEmail);
		Transaction transaction = transactionRepository.findOwnedByIdForUpdate(transactionId, owner.getId())
				.orElseThrow(TransactionNotFoundException::new);
		Long categoryId = currentCategoryId(transaction);
		if (categoryId == null
				|| categoryRepository.findByIdAndUserId(categoryId, owner.getId()).isEmpty()) {
			throw new TransactionNotFoundException();
		}
		transactionRepository.delete(transaction);
		transactionRepository.flush();
	}

	@Transactional(readOnly = true)
	public TransactionResponse getTransaction(String authenticatedEmail, Long transactionId) {
		requireTransactionId(transactionId);
		User owner = findOwner(authenticatedEmail);
		return transactionRepository.findByIdAndUserId(transactionId, owner.getId())
				.map(TransactionMapper::toResponse)
				.orElseThrow(TransactionNotFoundException::new);
	}

	@Transactional(readOnly = true)
	public TransactionPageResponse getTransactions(String authenticatedEmail, TransactionFilter filter) {
		Objects.requireNonNull(filter, "Transaction filter is required");
		List<String> errors = TransactionFilterValidator.validate(filter);
		if (!errors.isEmpty()) {
			throw new InvalidTransactionFilterException(errors);
		}

		User owner = findOwner(authenticatedEmail);
		Page<Transaction> page = transactionRepository.findAll(
				TransactionSpecifications.from(owner.getId(), filter),
				TransactionPageRequests.from(filter));
		return TransactionPageResponse.from(page.map(TransactionMapper::toResponse));
	}

	private User lockOwner(String authenticatedEmail) {
		String normalizedEmail = EmailNormalizer.normalize(authenticatedEmail);
		return userRepository.findByEmailForUpdate(normalizedEmail)
				.orElseThrow(() -> new UsernameNotFoundException(USER_NOT_FOUND));
	}

	private User findOwner(String authenticatedEmail) {
		String normalizedEmail = EmailNormalizer.normalize(authenticatedEmail);
		return userRepository.findByEmail(normalizedEmail)
				.orElseThrow(() -> new UsernameNotFoundException(USER_NOT_FOUND));
	}

	private Map<Long, Category> lockOwnedCategories(User owner, Long existingCategoryId, Long destinationCategoryId) {
		TreeSet<Long> categoryIds = new TreeSet<>();
		if (existingCategoryId != null) {
			categoryIds.add(existingCategoryId);
		}
		if (destinationCategoryId != null) {
			categoryIds.add(destinationCategoryId);
		}
		Map<Long, Category> locked = new LinkedHashMap<>();
		for (Long categoryId : categoryIds) {
			categoryRepository.findOwnedByIdForUpdate(categoryId, owner.getId())
					.ifPresent(category -> locked.put(categoryId, category));
		}
		return locked;
	}

	private static Long currentCategoryId(Transaction transaction) {
		if (transaction.getCategory() == null) {
			return null;
		}
		return transaction.getCategory().getId();
	}

	private static boolean ownedBy(Category category, User owner) {
		return category != null && category.getUser() != null && owner.getId().equals(category.getUser().getId());
	}

	private static void requireTransactionId(Long transactionId) {
		if (transactionId == null || transactionId <= 0) {
			throw new InvalidTransactionIdException();
		}
	}

}
