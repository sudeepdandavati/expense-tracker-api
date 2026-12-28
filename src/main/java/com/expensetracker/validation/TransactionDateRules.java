package com.expensetracker.validation;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Objects;

/**
 * Supported stored-transaction date rules.
 *
 * <p>Lexical parsing belongs to {@link StrictTransactionLocalDateDeserializer}.
 * This class applies the calendar range and the UTC future-date restriction
 * using an injectable {@link Clock}. Filter dates may be in the future and
 * are not checked here.
 */
public final class TransactionDateRules {

	public static final LocalDate EARLIEST_DATE = LocalDate.of(1000, 1, 1);

	public static final LocalDate LATEST_FILTER_DATE = LocalDate.of(9999, 12, 31);

	private TransactionDateRules() {
	}

	public static LocalDate utcToday(Clock clock) {
		Objects.requireNonNull(clock, "clock");
		return LocalDate.now(clock.withZone(ZoneOffset.UTC));
	}

	public static boolean isSupportedStoredDate(LocalDate date) {
		return date != null && !date.isBefore(EARLIEST_DATE);
	}

	public static boolean isFutureStoredDate(LocalDate date, Clock clock) {
		return date != null && date.isAfter(utcToday(clock));
	}

	public static boolean isSupportedFilterDate(LocalDate date) {
		return date != null && !date.isBefore(EARLIEST_DATE) && !date.isAfter(LATEST_FILTER_DATE);
	}

}
