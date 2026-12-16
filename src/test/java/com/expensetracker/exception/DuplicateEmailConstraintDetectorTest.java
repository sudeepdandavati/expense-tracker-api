package com.expensetracker.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class DuplicateEmailConstraintDetectorTest {

	@Test
	void isDuplicateEmailViolation_detectsNamedUsersEmailConstraint() {
		ConstraintViolationException constraintViolation = new ConstraintViolationException(
				"duplicate", null, "uk_users_email");
		DataIntegrityViolationException exception = new DataIntegrityViolationException("duplicate",
				constraintViolation);

		assertThat(DuplicateEmailConstraintDetector.isDuplicateEmailViolation(exception)).isTrue();
	}

	@Test
	void isDuplicateEmailViolation_detectsH2StyleUniqueEmailMessage() {
		DataIntegrityViolationException exception = new DataIntegrityViolationException(
				"Unique index or primary key violation: PUBLIC.UK_USERS_EMAIL_INDEX_4 ON PUBLIC.USERS(EMAIL)");

		assertThat(DuplicateEmailConstraintDetector.isDuplicateEmailViolation(exception)).isTrue();
	}

	@Test
	void isDuplicateEmailViolation_rejectsUnrelatedConstraint() {
		ConstraintViolationException constraintViolation = new ConstraintViolationException(
				"foreign key", null, "fk_categories_user");
		DataIntegrityViolationException exception = new DataIntegrityViolationException("foreign key",
				constraintViolation);

		assertThat(DuplicateEmailConstraintDetector.isDuplicateEmailViolation(exception)).isFalse();
	}

}