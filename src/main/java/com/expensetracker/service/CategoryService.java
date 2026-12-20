package com.expensetracker.service;

import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.expensetracker.dto.request.CategoryCreateRequest;
import com.expensetracker.dto.request.CategoryUpdateRequest;
import com.expensetracker.dto.response.CategoryResponse;
import com.expensetracker.entity.Category;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;
import com.expensetracker.exception.CategoryInUseException;
import com.expensetracker.exception.CategoryNotFoundException;
import com.expensetracker.exception.DuplicateCategoryConstraintDetector;
import com.expensetracker.exception.DuplicateCategoryException;
import com.expensetracker.mapper.CategoryMapper;
import com.expensetracker.repository.CategoryRepository;
import com.expensetracker.repository.TransactionRepository;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.util.EmailNormalizer;

/**
 * Ownership-scoped category operations.
 *
 * <p>The authenticated email is a trusted principal supplied by
 * {@code CategoryController} from Spring Security. It is not read from the request body.
 * {@link EmailNormalizer} is the only email normalization used here. A missing
 * user raises {@link UsernameNotFoundException} with the message
 * {@code User not found}, the same failure {@code AuthService} uses. No
 * category data is returned or changed in that case. ADMIN and USER follow
 * the same owner-scoped queries.
 *
 * <p>Create and update accept a non-null request that the controller has
 * already validated. Building the record normalizes text, but it does not run
 * Bean Validation. This service does not repeat those constraints. Category
 * ids are supplied by the controller. Zero, negative, nonnumeric, and
 * overflowing ids are rejected there. An unknown id and another user's id
 * both raise {@link CategoryNotFoundException}.
 *
 * <p>Mutations use {@code READ_COMMITTED} when the method starts the
 * transaction or joins one that is not already active. The annotation does
 * not change the isolation of an incompatible outer transaction.
 * {@code CategoryController} should call these methods without such an outer transaction.
 * Locks end when the transaction completes. The lock order is the owning user,
 * then the owned category. A type change on a category that any transaction
 * references is rejected before the duplicate name/type check.
 *
 * <p>A database foreign key remains the backstop if a delete bypasses this
 * protocol, including a direct SQL writer. An unidentified integrity failure
 * is not translated. Future transaction writes that change a category
 * reference, or that rely on category type, must use the same owner-then-category
 * order. When more than one category is locked, lock the category ids in
 * ascending order. These locks do not make direct SQL safe.
 */
@Service
public class CategoryService {

	private static final String USER_NOT_FOUND = "User not found";

	private final UserRepository userRepository;
	private final CategoryRepository categoryRepository;
	private final TransactionRepository transactionRepository;

	public CategoryService(UserRepository userRepository, CategoryRepository categoryRepository,
			TransactionRepository transactionRepository) {
		this.userRepository = userRepository;
		this.categoryRepository = categoryRepository;
		this.transactionRepository = transactionRepository;
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public CategoryResponse createCategory(String authenticatedEmail, CategoryCreateRequest request) {
		if (request == null) {
			throw new NullPointerException("Category create request is required");
		}
		User owner = lockOwner(authenticatedEmail);
		if (categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(owner.getId(), request.name(), request.type())) {
			throw new DuplicateCategoryException();
		}

		Category category = new Category(request.name(), request.type(), request.description(), owner);
		try {
			Category saved = categoryRepository.saveAndFlush(category);
			return CategoryMapper.toResponse(saved);
		}
		catch (DataIntegrityViolationException exception) {
			if (DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(exception)) {
				throw new DuplicateCategoryException(exception);
			}
			throw exception;
		}
	}

	@Transactional(readOnly = true)
	public List<CategoryResponse> getCategories(String authenticatedEmail, TransactionType type) {
		User owner = findOwner(authenticatedEmail);
		List<Category> categories = type == null
				? categoryRepository.findByUserIdOrderByNameAscIdAsc(owner.getId())
				: categoryRepository.findByUserIdAndTypeOrderByNameAscIdAsc(owner.getId(), type);
		return categories.stream().map(CategoryMapper::toResponse).toList();
	}

	@Transactional(readOnly = true)
	public CategoryResponse getCategoryById(String authenticatedEmail, Long categoryId) {
		User owner = findOwner(authenticatedEmail);
		return categoryRepository.findByIdAndUserId(categoryId, owner.getId())
				.map(CategoryMapper::toResponse)
				.orElseThrow(CategoryNotFoundException::new);
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public CategoryResponse updateCategory(String authenticatedEmail, Long categoryId, CategoryUpdateRequest request) {
		if (request == null) {
			throw new NullPointerException("Category update request is required");
		}
		User owner = lockOwner(authenticatedEmail);
		Category category = lockOwnedCategory(categoryId, owner);
		if (request.type() != category.getType() && transactionRepository.existsByCategoryId(category.getId())) {
			throw CategoryInUseException.of(CategoryInUseException.Reason.TYPE_CHANGE);
		}
		if (categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(
				owner.getId(), request.name(), request.type(), category.getId())) {
			throw new DuplicateCategoryException();
		}

		category.setName(request.name());
		category.setType(request.type());
		category.setDescription(request.description());
		try {
			Category saved = categoryRepository.saveAndFlush(category);
			return CategoryMapper.toResponse(saved);
		}
		catch (DataIntegrityViolationException exception) {
			if (DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(exception)) {
				throw new DuplicateCategoryException(exception);
			}
			throw exception;
		}
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public void deleteCategory(String authenticatedEmail, Long categoryId) {
		User owner = lockOwner(authenticatedEmail);
		Category category = lockOwnedCategory(categoryId, owner);
		if (transactionRepository.existsByCategoryId(category.getId())) {
			throw CategoryInUseException.of(CategoryInUseException.Reason.DELETE);
		}
		categoryRepository.delete(category);
		categoryRepository.flush();
	}

	private Category lockOwnedCategory(Long categoryId, User owner) {
		return categoryRepository.findOwnedByIdForUpdate(categoryId, owner.getId())
				.orElseThrow(CategoryNotFoundException::new);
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

}
