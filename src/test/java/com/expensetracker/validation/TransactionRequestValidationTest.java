package com.expensetracker.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.expensetracker.dto.request.TransactionRequest;
import com.expensetracker.entity.TransactionType;

import jakarta.validation.Validation;
import jakarta.validation.Validator;

class TransactionRequestValidationTest {

	private static final Clock UTC_CLOCK = Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC);

	private static Validator beanValidator;

	private static TransactionRequestValidator requestValidator;

	@BeforeAll
	static void setUp() {
		beanValidator = Validation.buildDefaultValidatorFactory().getValidator();
		requestValidator = new TransactionRequestValidator(beanValidator, UTC_CLOCK);
	}

	@Test
	void validProgrammaticRequestIsAccepted() {
		assertThat(requestValidator.isValid(validRequest(new BigDecimal("250.50"), "Lunch"))).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "0.01", "1", "1.0", "1.00", "250.50", "9999999999999.99" })
	void programmaticAmountsInRangeAreAccepted(String amount) {
		assertThat(beanValidator.validate(validRequest(new BigDecimal(amount), null))).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "0.00", "-0.01", "-100", "0.001", "10.123", "10.500", "10000000000000",
			"9999999999999.999" })
	void programmaticInvalidAmountsAreRejectedWithoutRounding(String amount) {
		TransactionRequest request = validRequest(new BigDecimal(amount), null);

		assertThat(beanValidator.validate(request)).isNotEmpty();
		assertThat(request.amount()).isEqualTo(new BigDecimal(amount));
	}

	@Test
	void programmaticExcessScaleIsRejectedEvenWhenStripTrailingZerosWouldPass() {
		BigDecimal padded = new BigDecimal("10.500");
		TransactionRequest request = validRequest(padded, null);

		assertThat(padded.scale()).isEqualTo(3);
		assertThat(beanValidator.validate(request))
				.anyMatch(violation -> "amount".equals(violation.getPropertyPath().toString()));
		assertThat(request.amount().scale()).isEqualTo(3);
	}

	@Test
	void omittedBlankAndUnicodeWhitespaceDescriptionsNormalizeToNull() {
		assertThat(validRequest(new BigDecimal("1.00"), null).description()).isNull();
		assertThat(validRequest(new BigDecimal("1.00"), "").description()).isNull();
		assertThat(validRequest(new BigDecimal("1.00"), " \t\n ").description()).isNull();
		assertThat(validRequest(new BigDecimal("1.00"), "\u00A0\u2007\u202F\u3000").description()).isNull();
	}

	@Test
	void surroundingUnicodeSpacesAreTrimmedAndInternalTextIsPreserved() {
		TransactionRequest request = validRequest(new BigDecimal("1.00"),
				"\u00A0Lunch  at\nCafe\u3000");

		assertThat(request.description()).isEqualTo("Lunch  at\nCafe");
		assertThat(requestValidator.isValid(request)).isTrue();
	}

	@Test
	void descriptionLengthUsesNormalizedUtf16Units() {
		String fiveHundred = "D".repeat(500);
		String fiveHundredOne = "D".repeat(501);
		TransactionRequest accepted = validRequest(new BigDecimal("1.00"), "  " + fiveHundred + "  ");
		TransactionRequest rejected = validRequest(new BigDecimal("1.00"), fiveHundredOne);

		assertThat(accepted.description()).hasSize(500);
		assertThat(requestValidator.isValid(accepted)).isTrue();
		assertThat(beanValidator.validate(rejected))
				.anyMatch(violation -> "description".equals(violation.getPropertyPath().toString()));
	}

	@Test
	void supplementaryCharactersCountAsTwoUtf16Units() {
		String emoji = "\uD83D\uDE00";
		String exactlyFiveHundred = emoji.repeat(250);
		String overLimit = exactlyFiveHundred + "A";

		assertThat(exactlyFiveHundred).hasSize(500);
		assertThat(requestValidator.isValid(validRequest(new BigDecimal("1.00"), exactlyFiveHundred))).isTrue();
		assertThat(beanValidator.validate(validRequest(new BigDecimal("1.00"), overLimit)))
				.anyMatch(violation -> "description".equals(violation.getPropertyPath().toString()));
	}

	@Test
	void formatCharactersArePreserved() {
		TransactionRequest request = validRequest(new BigDecimal("1.00"), "\u200BLunch\uFEFF");

		assertThat(request.description()).isEqualTo("\u200BLunch\uFEFF");
		assertThat(requestValidator.isValid(request)).isTrue();
	}

	@Test
	void utcClockRejectsTomorrowAndAcceptsToday() {
		assertThat(requestValidator.isValid(datedRequest(LocalDate.of(2026, 12, 21)))).isTrue();
		assertThat(requestValidator.validate(datedRequest(LocalDate.of(2026, 12, 22))))
				.contains("transactionDate: " + TransactionRequestValidator.FUTURE_DATE_MESSAGE);
	}

	@Test
	void utcBoundaryUsesUtcDateWhenClockZoneDiffers() {
		Clock losAngeles = Clock.fixed(Instant.parse("2026-12-21T02:00:00Z"), ZoneId.of("America/Los_Angeles"));
		TransactionRequestValidator validator = new TransactionRequestValidator(beanValidator, losAngeles);

		assertThat(LocalDate.now(losAngeles)).isEqualTo(LocalDate.of(2026, 12, 20));
		assertThat(TransactionDateRules.utcToday(losAngeles)).isEqualTo(LocalDate.of(2026, 12, 21));
		assertThat(validator.isValid(datedRequest(LocalDate.of(2026, 12, 21)))).isTrue();
		assertThat(validator.validate(datedRequest(LocalDate.of(2026, 12, 22))))
				.contains("transactionDate: " + TransactionRequestValidator.FUTURE_DATE_MESSAGE);
	}

	@Test
	void programmaticDateBeforeSupportedRangeIsRejected() {
		assertThat(requestValidator.validate(datedRequest(LocalDate.of(999, 12, 31))))
				.contains("transactionDate: " + TransactionRequestValidator.UNSUPPORTED_DATE_MESSAGE);
	}

	@Test
	void earliestSupportedDateIsAccepted() {
		assertThat(requestValidator.isValid(datedRequest(LocalDate.of(1000, 1, 1)))).isTrue();
	}

	private static TransactionRequest validRequest(BigDecimal amount, String description) {
		return new TransactionRequest(amount, TransactionType.EXPENSE, description, LocalDate.of(2026, 12, 21), 1L);
	}

	private static TransactionRequest datedRequest(LocalDate date) {
		return new TransactionRequest(new BigDecimal("1.00"), TransactionType.EXPENSE, null, date, 1L);
	}

}
