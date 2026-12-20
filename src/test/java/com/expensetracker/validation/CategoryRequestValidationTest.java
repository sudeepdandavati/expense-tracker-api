package com.expensetracker.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.RecordComponent;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import com.expensetracker.dto.request.CategoryCreateRequest;
import com.expensetracker.dto.request.CategoryUpdateRequest;
import com.expensetracker.entity.TransactionType;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

class CategoryRequestValidationTest {

	private static final String NAME_REQUIRED = "Category name is required";

	private static final String NAME_TOO_LONG = "Category name must be at most 100 characters";

	private static final String TYPE_REQUIRED = "Category type is required";

	private static final String DESCRIPTION_TOO_LONG = "Category description must be at most 255 characters";

	private static Validator validator;

	@BeforeAll
	static void setUpValidator() {
		ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
		validator = factory.getValidator();
	}

	@ParameterizedTest
	@EnumSource(RequestKind.class)
	void validExpenseAndIncomeRequestsAreAccepted(RequestKind kind) {
		assertThat(violations(kind, "Groceries", TransactionType.EXPENSE, "Weekly food")).isEmpty();
		assertThat(value(kind, "Salary", TransactionType.INCOME, "Monthly pay").type()).isEqualTo(TransactionType.INCOME);
		assertThat(violations(kind, "Salary", TransactionType.INCOME, "Monthly pay")).isEmpty();
	}

	@ParameterizedTest
	@EnumSource(RequestKind.class)
	void nullEmptyAndWhitespaceNamesAreRejected(RequestKind kind) {
		assertViolation(kind, null, TransactionType.EXPENSE, null, "name", NAME_REQUIRED);
		assertViolation(kind, "", TransactionType.EXPENSE, null, "name", NAME_REQUIRED);
		assertViolation(kind, " \t\n ", TransactionType.EXPENSE, null, "name", NAME_REQUIRED);
		assertThat(value(kind, " \t\n ", TransactionType.EXPENSE, null).name()).isEmpty();
	}

	@ParameterizedTest
	@EnumSource(RequestKind.class)
	void nameLengthBoundariesUseNormalizedJavaStringLength(RequestKind kind) {
		assertThat(violations(kind, "A", TransactionType.EXPENSE, null)).isEmpty();
		assertThat(violations(kind, "N".repeat(100), TransactionType.EXPENSE, null)).isEmpty();
		assertViolation(kind, "N".repeat(101), TransactionType.EXPENSE, null, "name", NAME_TOO_LONG);

		assertThat(violations(kind, "  " + "N".repeat(100) + "  ", TransactionType.EXPENSE, null)).isEmpty();
		assertThat(value(kind, "  " + "N".repeat(100) + "  ", TransactionType.EXPENSE, null).name()).hasSize(100);

		assertViolation(kind, "  " + "N".repeat(101) + "  ", TransactionType.EXPENSE, null, "name", NAME_TOO_LONG);
		assertThat(value(kind, "  " + "N".repeat(101) + "  ", TransactionType.EXPENSE, null).name()).hasSize(101);
	}

	@ParameterizedTest
	@EnumSource(RequestKind.class)
	void nullTypeIsRejected(RequestKind kind) {
		assertViolation(kind, "Groceries", null, null, "type", TYPE_REQUIRED);
	}

	@ParameterizedTest
	@EnumSource(RequestKind.class)
	void descriptionsAreOptionalAndBlankBecomesNull(RequestKind kind) {
		ValidatedRequest nullDescription = value(kind, "Groceries", TransactionType.EXPENSE, null);
		assertThat(nullDescription.description()).isNull();
		assertThat(violations(kind, "Groceries", TransactionType.EXPENSE, null)).isEmpty();

		assertThat(value(kind, "Groceries", TransactionType.EXPENSE, "").description()).isNull();
		assertThat(value(kind, "Groceries", TransactionType.EXPENSE, " \t\n ").description()).isNull();
		assertThat(violations(kind, "Groceries", TransactionType.EXPENSE, " \t\n ")).isEmpty();
	}

	@ParameterizedTest
	@EnumSource(RequestKind.class)
	void descriptionLengthBoundariesUseNormalizedJavaStringLength(RequestKind kind) {
		assertThat(violations(kind, "Groceries", TransactionType.EXPENSE, "D".repeat(255))).isEmpty();
		assertViolation(kind, "Groceries", TransactionType.EXPENSE, "D".repeat(256), "description", DESCRIPTION_TOO_LONG);

		ValidatedRequest trimmed = value(kind, "Groceries", TransactionType.EXPENSE, "  " + "D".repeat(255) + "  ");
		assertThat(trimmed.description()).hasSize(255);
		assertThat(violations(kind, "Groceries", TransactionType.EXPENSE, "  " + "D".repeat(255) + "  ")).isEmpty();

		assertViolation(kind, "Groceries", TransactionType.EXPENSE, "  " + "D".repeat(256) + "  ", "description",
				DESCRIPTION_TOO_LONG);
	}

	@ParameterizedTest
	@EnumSource(RequestKind.class)
	void displayCapitalizationAndInternalWhitespaceArePreserved(RequestKind kind) {
		ValidatedRequest request = value(kind, "  Food  Budget  ", TransactionType.EXPENSE, "  Weekly  shop  ");

		assertThat(request.name()).isEqualTo("Food  Budget");
		assertThat(request.description()).isEqualTo("Weekly  shop");
		assertThat(violations(kind, "  Food  Budget  ", TransactionType.EXPENSE, "  Weekly  shop  ")).isEmpty();
	}

	@ParameterizedTest
	@EnumSource(RequestKind.class)
	void unicodeSpacesAreTrimmedBeforeValidation(RequestKind kind) {
		assertViolation(kind, "\u00A0\u00A0", TransactionType.EXPENSE, null, "name", NAME_REQUIRED);
		assertViolation(kind, " \u00A0\t\u3000", TransactionType.EXPENSE, null, "name", NAME_REQUIRED);

		assertThat(value(kind, "\u00A0Groceries\u00A0", TransactionType.EXPENSE, null).name()).isEqualTo("Groceries");
		assertThat(value(kind, "\u2007Groceries\u2007", TransactionType.EXPENSE, null).name()).isEqualTo("Groceries");
		assertThat(value(kind, "\u202FGroceries\u202F", TransactionType.EXPENSE, null).name()).isEqualTo("Groceries");
		assertThat(value(kind, "\u3000Groceries\u3000", TransactionType.INCOME, "Café").name()).isEqualTo("Groceries");
		assertThat(violations(kind, "\u3000Groceries\u3000", TransactionType.INCOME, "Café")).isEmpty();

		assertThat(violations(kind, "\u00A0" + "N".repeat(100) + "\u00A0", TransactionType.EXPENSE, null)).isEmpty();
		assertThat(value(kind, "\u00A0" + "N".repeat(100) + "\u00A0", TransactionType.EXPENSE, null).name()).hasSize(100);
		assertViolation(kind, "\u3000" + "N".repeat(101) + "\u3000", TransactionType.EXPENSE, null, "name", NAME_TOO_LONG);

		assertThat(value(kind, "Groceries", TransactionType.EXPENSE, "\u00A0\u2007\u202F\u3000").description()).isNull();
		assertThat(violations(kind, "Groceries", TransactionType.EXPENSE, "\u00A0\u2007\u202F\u3000")).isEmpty();
		assertThat(value(kind, "Groceries", TransactionType.EXPENSE, "\u3000" + "D".repeat(255) + "\u3000").description())
				.hasSize(255);
		assertThat(violations(kind, "Groceries", TransactionType.EXPENSE, "\u3000" + "D".repeat(255) + "\u3000")).isEmpty();
		assertViolation(kind, "Groceries", TransactionType.EXPENSE, "\u00A0" + "D".repeat(256) + "\u00A0", "description",
				DESCRIPTION_TOO_LONG);

		ValidatedRequest preserved = value(kind, "\u00A0Food\u00A0Budget\u3000", TransactionType.EXPENSE, "\u3000Café\u00A0shop\u3000");
		assertThat(preserved.name()).isEqualTo("Food\u00A0Budget");
		assertThat(preserved.description()).isEqualTo("Café\u00A0shop");
		assertViolation(kind, "Groceries", null, null, "type", TYPE_REQUIRED);
	}

	@Test
	void sizeCountsJavaStringLengthRatherThanGraphemeClusters() {
		String fiftyEmoji = "😀".repeat(50);
		String fiftyOneEmoji = "😀".repeat(51);
		assertThat(fiftyEmoji.length()).isEqualTo(100);
		assertThat(fiftyEmoji.codePointCount(0, fiftyEmoji.length())).isEqualTo(50);
		assertThat(fiftyOneEmoji.length()).isEqualTo(102);

		assertThat(validator.validate(new CategoryCreateRequest(fiftyEmoji, TransactionType.EXPENSE, null))).isEmpty();
		assertThat(validator.validate(new CategoryCreateRequest(fiftyOneEmoji, TransactionType.EXPENSE, null)))
				.anyMatch(violation -> "name".equals(violation.getPropertyPath().toString())
						&& NAME_TOO_LONG.equals(violation.getMessage()));
	}

	@ParameterizedTest
	@MethodSource("requestTypes")
	void recordsExposeOnlyNameTypeAndDescription(Class<?> requestType) {
		assertThat(requestType.getRecordComponents())
				.extracting(RecordComponent::getName)
				.containsExactly("name", "type", "description");
	}

	private static Stream<Arguments> requestTypes() {
		return Stream.of(Arguments.of(CategoryCreateRequest.class), Arguments.of(CategoryUpdateRequest.class));
	}

	private static void assertViolation(RequestKind kind, String name, TransactionType type, String description,
			String field, String message) {
		assertThat(violations(kind, name, type, description)).anyMatch(violation ->
				field.equals(violation.getPropertyPath().toString()) && message.equals(violation.getMessage()));
	}

	private static Set<? extends ConstraintViolation<?>> violations(RequestKind kind, String name, TransactionType type,
			String description) {
		if (kind == RequestKind.CREATE) {
			return validator.validate(new CategoryCreateRequest(name, type, description));
		}
		return validator.validate(new CategoryUpdateRequest(name, type, description));
	}

	private static ValidatedRequest value(RequestKind kind, String name, TransactionType type, String description) {
		if (kind == RequestKind.CREATE) {
			CategoryCreateRequest request = new CategoryCreateRequest(name, type, description);
			return new ValidatedRequest(request.name(), request.type(), request.description());
		}
		CategoryUpdateRequest request = new CategoryUpdateRequest(name, type, description);
		return new ValidatedRequest(request.name(), request.type(), request.description());
	}

	private enum RequestKind {
		CREATE,
		UPDATE
	}

	private record ValidatedRequest(String name, TransactionType type, String description) {
	}

}
