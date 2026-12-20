package com.expensetracker.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.sql.SQLException;
import java.util.Set;

import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import com.expensetracker.entity.Category;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;
import com.expensetracker.repository.CategoryRepository;
import com.expensetracker.repository.UserRepository;

class DuplicateCategoryConstraintDetectorTest {

	private static final String CONSTRAINT = "uk_categories_user_name_type";

	private static final String H2_MESSAGE = "Unique index or primary key violation: "
			+ "\"PUBLIC.UK_CATEGORIES_USER_NAME_TYPE INDEX PUBLIC.UK_CATEGORIES_USER_NAME_TYPE_INDEX_6 "
			+ "ON PUBLIC.CATEGORIES(USER_ID NULLS FIRST, NAME NULLS FIRST, TYPE NULLS FIRST)\"";

	@Test
	void nullInputReturnsFalse() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(null)).isFalse();
	}

	@Test
	void unrelatedRuntimeExceptionReturnsFalse() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				new IllegalStateException("unavailable"))).isFalse();
	}

	@Test
	void confirmedUniqueConstraintReturnsTrue() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(null, ConstraintKind.UNIQUE, CONSTRAINT))).isTrue();
	}

	@Test
	void confirmedMysqlDuplicateConstraintReturnsTrue() {
		SQLException sqlException = mysqlDuplicate("Duplicate entry '1-Food-EXPENSE' for key '" + CONSTRAINT + "'");

		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(sqlException, ConstraintKind.UNIQUE, CONSTRAINT))).isTrue();
	}

	@Test
	void confirmedH2UniqueConstraintMessageReturnsTrue() {
		SQLException sqlException = new SQLException(H2_MESSAGE, "23505", 23505);

		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(sqlException, ConstraintKind.OTHER, "UK_CATEGORIES_USER_NAME_TYPE_INDEX_6")))
				.isTrue();
	}

	@Test
	void quotedConstraintNameReturnsTrue() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(null, ConstraintKind.UNIQUE, "\"" + CONSTRAINT + "\""))).isTrue();
	}

	@Test
	void qualifiedConstraintNameReturnsTrue() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(null, ConstraintKind.UNIQUE, "PUBLIC." + CONSTRAINT.toUpperCase()))).isTrue();
	}

	@Test
	void h2BackingIndexNameReturnsTrue() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(new SQLException("unique", "23505", 23505), ConstraintKind.OTHER,
						"UK_CATEGORIES_USER_NAME_TYPE_INDEX_6"))).isTrue();
	}

	@Test
	void nestedDataIntegrityViolationReturnsTrue() {
		DataIntegrityViolationException nested = new DataIntegrityViolationException("inner",
				hibernateViolation(null, ConstraintKind.UNIQUE, CONSTRAINT));
		DataIntegrityViolationException outer = new DataIntegrityViolationException("outer", nested);

		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(outer)).isTrue();
	}

	@Test
	void unrelatedUniqueConstraintReturnsFalse() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(new SQLException("unique", "23505", 23505), ConstraintKind.UNIQUE,
						"uk_orders_number"))).isFalse();
	}

	@Test
	void usersEmailConstraintReturnsFalse() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(new SQLException("unique", "23505", 23505), ConstraintKind.UNIQUE,
						"uk_users_email"))).isFalse();
	}

	@Test
	void similarPrefixReturnsFalse() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(null, ConstraintKind.UNIQUE, CONSTRAINT + "_archive"))).isFalse();
	}

	@Test
	void similarSuffixReturnsFalse() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(null, ConstraintKind.UNIQUE, "backup_" + CONSTRAINT))).isFalse();
	}

	@Test
	void mysql1062WithUnknownConstraintReturnsFalse() {
		SQLException sqlException = mysqlDuplicate("Duplicate entry '1-Food-EXPENSE' for key 'categories.other_index'");

		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(sqlException, ConstraintKind.UNIQUE, "other_index"))).isFalse();
	}

	@Test
	void sqlState23505WithUnknownConstraintReturnsFalse() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(new SQLException("unique", "23505", 23505), ConstraintKind.OTHER,
						"some_other_unique"))).isFalse();
	}

	@Test
	void foreignKeyViolationReturnsFalse() {
		SQLException sqlException = new SQLException("Cannot delete or update a parent row", "23000", 1452);

		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(sqlException, ConstraintKind.FOREIGN_KEY, "fk_transactions_category"))).isFalse();
	}

	@Test
	void notNullViolationReturnsFalse() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(new SQLException("null", "23502", 23502), ConstraintKind.NOT_NULL,
						CONSTRAINT))).isFalse();
	}

	@Test
	void checkConstraintViolationReturnsFalse() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				hibernateViolation(new SQLException("check", "23514", 23514), ConstraintKind.CHECK,
						CONSTRAINT))).isFalse();
	}

	@Test
	void jakartaValidationExceptionReturnsFalse() {
		jakarta.validation.ConstraintViolationException exception = new jakarta.validation.ConstraintViolationException(
				"uk_categories_user_name_type unique failed", Set.of());

		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(exception)).isFalse();
	}

	@Test
	void misleadingMessageReturnsFalse() {
		RuntimeException exception = new RuntimeException(
				"Duplicate entry 'Food' for key '" + CONSTRAINT + "' unique index or primary key violation");

		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(exception)).isFalse();
	}

	@Test
	void causeChainTraversalTerminates() {
		LoopingException looping = new LoopingException();
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(looping)).isFalse();

		Throwable buried = hibernateViolation(null, ConstraintKind.UNIQUE, CONSTRAINT);
		for (int depth = 0; depth < 20; depth++) {
			buried = new RuntimeException("wrap", buried);
		}
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(buried)).isFalse();
	}

	@Test
	void constraintNameWithoutUniqueEvidenceReturnsFalse() {
		assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(
				new ConstraintViolationException("could not execute statement", null, CONSTRAINT))).isFalse();
	}

	@Nested
	@DataJpaTest
	@ActiveProfiles("test")
	class RealH2CategoryUniqueConstraintTest {

		@Autowired
		private CategoryRepository categoryRepository;

		@Autowired
		private UserRepository userRepository;

		@Autowired
		private TestEntityManager entityManager;

		@Test
		void persistedH2DuplicateIsDetected() {
			User owner = userRepository.save(new User("Owner", "detector-owner@example.com", "secret"));
			entityManager.flush();
			categoryRepository.saveAndFlush(new Category("Food", TransactionType.EXPENSE, owner));
			entityManager.clear();
			User reloaded = userRepository.findById(owner.getId()).orElseThrow();

			Throwable thrown = catchThrowable(() -> categoryRepository.saveAndFlush(
					new Category("Food", TransactionType.EXPENSE, reloaded)));

			assertThat(thrown).isInstanceOf(DataIntegrityViolationException.class);
			assertThat(DuplicateCategoryConstraintDetector.isDuplicateCategoryConstraintViolation(thrown)).isTrue();
		}

	}

	private static ConstraintViolationException hibernateViolation(SQLException sqlException, ConstraintKind kind,
			String constraintName) {
		return new ConstraintViolationException("could not execute statement", sqlException, kind, constraintName);
	}

	private static SQLException mysqlDuplicate(String message) {
		return new SQLException(message, "23000", 1062);
	}

	private static final class LoopingException extends RuntimeException {

		@Override
		public synchronized Throwable getCause() {
			return this;
		}

	}

}
