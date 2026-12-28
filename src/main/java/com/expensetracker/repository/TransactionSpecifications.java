package com.expensetracker.repository;

import java.time.LocalDate;

import org.springframework.data.jpa.domain.Specification;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;

/**
 * Owner-scoped transaction list predicates. Every user-facing list query must
 * start from a valid owner id. The owner predicate requires both the transaction
 * owner and the associated category owner to match that id, so an inconsistent
 * cross-owner category reference is excluded. Optional filters are combined with
 * AND and never replace those ownership predicates. Raw HTTP query strings are
 * not parsed here.
 */
public final class TransactionSpecifications {

	private TransactionSpecifications() {
	}

	public static Specification<Transaction> ownedBy(Long ownerId) {
		requireOwnerId(ownerId);
		return (root, query, criteriaBuilder) -> criteriaBuilder.and(
				criteriaBuilder.equal(root.get("user").get("id"), ownerId),
				criteriaBuilder.equal(root.get("category").get("user").get("id"), ownerId));
	}

	public static Specification<Transaction> from(Long ownerId, TransactionFilter filter) {
		Specification<Transaction> specification = ownedBy(ownerId);
		if (filter == null) {
			return specification;
		}
		TransactionFilter resolved = filter.withDefaults();
		if (resolved.type() != null) {
			specification = specification.and(hasType(resolved.type()));
		}
		if (resolved.categoryId() != null) {
			specification = specification.and(hasCategoryId(resolved.categoryId()));
		}
		if (resolved.startDate() != null) {
			specification = specification.and(onOrAfter(resolved.startDate()));
		}
		if (resolved.endDate() != null) {
			specification = specification.and(onOrBefore(resolved.endDate()));
		}
		return specification;
	}

	private static Specification<Transaction> hasType(TransactionType type) {
		return (root, query, criteriaBuilder) -> criteriaBuilder.equal(root.get("type"), type);
	}

	private static Specification<Transaction> hasCategoryId(Long categoryId) {
		return (root, query, criteriaBuilder) -> criteriaBuilder.equal(root.get("category").get("id"), categoryId);
	}

	private static Specification<Transaction> onOrAfter(LocalDate startDate) {
		return (root, query, criteriaBuilder) -> criteriaBuilder.greaterThanOrEqualTo(root.get("transactionDate"),
				startDate);
	}

	private static Specification<Transaction> onOrBefore(LocalDate endDate) {
		return (root, query, criteriaBuilder) -> criteriaBuilder.lessThanOrEqualTo(root.get("transactionDate"), endDate);
	}

	private static void requireOwnerId(Long ownerId) {
		if (ownerId == null || ownerId <= 0) {
			throw new IllegalArgumentException("Transaction owner id is required");
		}
	}

}
