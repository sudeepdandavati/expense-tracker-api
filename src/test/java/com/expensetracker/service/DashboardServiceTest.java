package com.expensetracker.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.expensetracker.dto.request.DashboardPeriod;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.repository.dashboard.DashboardRepository;
import com.expensetracker.repository.dashboard.DashboardTotalsProjection;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    private static final Long USER_ID = 7L;

    private static final LocalDate TODAY =
            LocalDate.of(2026, 12, 29);

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-12-29T12:00:00Z"),
            ZoneOffset.UTC);

    @Mock
    private DashboardRepository dashboardRepository;

    @Mock
    private DashboardTotalsProjection totals;

    private DashboardService dashboardService;

    @BeforeEach
    void setUp() {

        dashboardService = new DashboardService(
                dashboardRepository,
                CLOCK);

        lenient().when(dashboardRepository.findFinancialTotals(
                anyLong(),
                any(LocalDate.class),
                any(LocalDate.class),
                eq(TransactionType.INCOME),
                eq(TransactionType.EXPENSE)))
                .thenReturn(totals);

        lenient().when(totals.getTotalIncome())
                .thenReturn(new BigDecimal("1000.00"));

        lenient().when(totals.getTotalExpenses())
                .thenReturn(new BigDecimal("250.00"));

        lenient().when(dashboardRepository.findMonthlySummary(
                anyLong(),
                any(LocalDate.class),
                any(LocalDate.class),
                eq(TransactionType.INCOME),
                eq(TransactionType.EXPENSE)))
                .thenReturn(List.of());

        lenient().when(dashboardRepository.findCategoryExpenses(
                anyLong(),
                any(LocalDate.class),
                any(LocalDate.class),
                eq(TransactionType.EXPENSE)))
                .thenReturn(List.of());

        lenient().when(dashboardRepository.findRecentTransactions(
                anyLong(), any()))
                .thenReturn(List.of());
    }

    @Test
    void nullPeriod_defaultsToCurrentCalendarYear() {

        var response = dashboardService.getDashboard(
                USER_ID, null, null, null);

        assertThat(response.startDate())
                .isEqualTo(LocalDate.of(2026, 1, 1));

        assertThat(response.endDate())
                .isEqualTo(TODAY);

        assertThat(response.summary().totalIncome())
                .isEqualByComparingTo("1000.00");

        assertThat(response.summary().totalExpenses())
                .isEqualByComparingTo("250.00");

        assertThat(response.summary().netBalance())
                .isEqualByComparingTo("750.00");
    }

    @ParameterizedTest
    @CsvSource({
        "YEAR,2026-01-01",
        "MONTH,2026-12-01",
        "LAST_6_MONTHS,2026-07-01",
        "LAST_12_MONTHS,2026-01-01"
    })
    void presetPeriods_resolveCorrectDateRanges(
            DashboardPeriod period,
            LocalDate expectedStart) {

        var response = dashboardService.getDashboard(
                USER_ID, period, null, null);

        assertThat(response.startDate())
                .isEqualTo(expectedStart);

        assertThat(response.endDate())
                .isEqualTo(TODAY);

        verify(dashboardRepository).findFinancialTotals(
                USER_ID,
                expectedStart,
                TODAY,
                TransactionType.INCOME,
                TransactionType.EXPENSE);
    }

    @Test
    void customPeriod_usesProvidedInclusiveDateRange() {

        LocalDate start = LocalDate.of(2026, 3, 10);
        LocalDate end = LocalDate.of(2026, 8, 20);

        var response = dashboardService.getDashboard(
                USER_ID,
                DashboardPeriod.CUSTOM,
                start,
                end);

        assertThat(response.startDate()).isEqualTo(start);
        assertThat(response.endDate()).isEqualTo(end);

        verify(dashboardRepository).findFinancialTotals(
                USER_ID,
                start,
                end,
                TransactionType.INCOME,
                TransactionType.EXPENSE);
    }

    @Test
    void customPeriod_rejectsMissingStartDate() {

        assertThatThrownBy(() ->
                dashboardService.getDashboard(
                        USER_ID,
                        DashboardPeriod.CUSTOM,
                        null,
                        TODAY))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(dashboardRepository);
    }

    @Test
    void customPeriod_rejectsMissingEndDate() {

        assertThatThrownBy(() ->
                dashboardService.getDashboard(
                        USER_ID,
                        DashboardPeriod.CUSTOM,
                        TODAY,
                        null))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(dashboardRepository);
    }

    @Test
    void customPeriod_rejectsStartDateAfterEndDate() {

        assertThatThrownBy(() ->
                dashboardService.getDashboard(
                        USER_ID,
                        DashboardPeriod.CUSTOM,
                        TODAY,
                        TODAY.minusDays(1)))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(dashboardRepository);
    }

    @Test
    void presetPeriod_rejectsCustomDates() {

        assertThatThrownBy(() ->
                dashboardService.getDashboard(
                        USER_ID,
                        DashboardPeriod.YEAR,
                        LocalDate.of(2026, 1, 1),
                        TODAY))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(dashboardRepository);
    }

    @ParameterizedTest
    @CsvSource({
        "0",
        "-1"
    })
    void invalidUserId_isRejected(Long userId) {

        assertThatThrownBy(() ->
                dashboardService.getDashboard(
                        userId,
                        DashboardPeriod.YEAR,
                        null,
                        null))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(dashboardRepository);
    }

    @Test
    void customPeriod_rejectsDatesOutsideSupportedRange() {

        assertThatThrownBy(() ->
                dashboardService.getDashboard(
                        USER_ID,
                        DashboardPeriod.CUSTOM,
                        LocalDate.of(999, 12, 31),
                        TODAY))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(dashboardRepository);
    }

}