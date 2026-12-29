package com.expensetracker.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.expensetracker.dto.request.DashboardPeriod;
import com.expensetracker.dto.response.CategoryExpenseResponse;
import com.expensetracker.dto.response.DashboardResponse;
import com.expensetracker.dto.response.DashboardSummaryResponse;
import com.expensetracker.dto.response.MonthlySummaryResponse;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.mapper.TransactionMapper;
import com.expensetracker.repository.dashboard.CategoryExpenseProjection;
import com.expensetracker.repository.dashboard.DashboardRepository;
import com.expensetracker.repository.dashboard.DashboardTotalsProjection;
import com.expensetracker.repository.dashboard.MonthlySummaryProjection;
import com.expensetracker.validation.TransactionDateRules;

@Service
@Transactional(readOnly = true)
public class DashboardService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private static final int RECENT_TRANSACTION_LIMIT = 5;

    private final DashboardRepository dashboardRepository;

    private final Clock clock;

    public DashboardService(
            DashboardRepository dashboardRepository,
            Clock clock) {

        this.dashboardRepository = Objects.requireNonNull(
                dashboardRepository, "dashboardRepository");

        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Returns the authenticated user's dashboard for the selected period.
     *
     * A null period defaults to the current calendar year.
     */
    public DashboardResponse getDashboard(
            Long userId,
            DashboardPeriod period,
            LocalDate startDate,
            LocalDate endDate) {

        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("Invalid user ID.");
        }

        DateRange range = resolveDateRange(
                period, startDate, endDate);

        DashboardTotalsProjection totals =
                dashboardRepository.findFinancialTotals(
                        userId,
                        range.startDate(),
                        range.endDate(),
                        TransactionType.INCOME,
                        TransactionType.EXPENSE);

        BigDecimal totalIncome = totals == null
                ? ZERO
                : safe(totals.getTotalIncome());

        BigDecimal totalExpenses = totals == null
                ? ZERO
                : safe(totals.getTotalExpenses());

        BigDecimal netBalance = totalIncome.subtract(totalExpenses);

        DashboardSummaryResponse summary =
                new DashboardSummaryResponse(
                        totalIncome,
                        totalExpenses,
                        netBalance);

        List<MonthlySummaryResponse> monthlySummaries =
                dashboardRepository.findMonthlySummary(
                        userId,
                        range.startDate(),
                        range.endDate(),
                        TransactionType.INCOME,
                        TransactionType.EXPENSE)
                .stream()
                .map(this::toMonthlyResponse)
                .toList();

        List<CategoryExpenseResponse> categoryExpenses =
                dashboardRepository.findCategoryExpenses(
                        userId,
                        range.startDate(),
                        range.endDate(),
                        TransactionType.EXPENSE)
                .stream()
                .map(this::toCategoryResponse)
                .toList();

        List<com.expensetracker.dto.response.TransactionResponse>
                recentTransactions =
                dashboardRepository.findRecentTransactions(
                        userId,
                        PageRequest.of(0, RECENT_TRANSACTION_LIMIT))
                .stream()
                .map(TransactionMapper::toResponse)
                .toList();

        return new DashboardResponse(
                range.startDate(),
                range.endDate(),
                summary,
                monthlySummaries,
                categoryExpenses,
                recentTransactions);
    }

    private DateRange resolveDateRange(
            DashboardPeriod requestedPeriod,
            LocalDate customStart,
            LocalDate customEnd) {

        DashboardPeriod period = requestedPeriod == null
                ? DashboardPeriod.YEAR
                : requestedPeriod;

        LocalDate today = TransactionDateRules.utcToday(clock);

        LocalDate start;
        LocalDate end = today;

        switch (period) {

            case YEAR -> {
                rejectCustomDates(customStart, customEnd);
                start = LocalDate.of(today.getYear(), 1, 1);
            }

            case MONTH -> {
                rejectCustomDates(customStart, customEnd);
                start = YearMonth.from(today).atDay(1);
            }

            case LAST_6_MONTHS -> {
                rejectCustomDates(customStart, customEnd);
                start = YearMonth.from(today)
                        .minusMonths(5)
                        .atDay(1);
            }

            case LAST_12_MONTHS -> {
                rejectCustomDates(customStart, customEnd);
                start = YearMonth.from(today)
                        .minusMonths(11)
                        .atDay(1);
            }

            case CUSTOM -> {
                if (customStart == null || customEnd == null) {
                    throw new IllegalArgumentException(
                            "Custom period requires both startDate and endDate.");
                }

                start = customStart;
                end = customEnd;
            }

            default -> throw new IllegalArgumentException(
                    "Unsupported dashboard period.");
        }

        if (!TransactionDateRules.isSupportedFilterDate(start)
                || !TransactionDateRules.isSupportedFilterDate(end)) {

            throw new IllegalArgumentException(
                    "Dashboard dates are outside the supported range.");
        }

        if (start.isAfter(end)) {
            throw new IllegalArgumentException(
                    "startDate must not be after endDate.");
        }

        return new DateRange(start, end);
    }

    private void rejectCustomDates(
            LocalDate startDate,
            LocalDate endDate) {

        if (startDate != null || endDate != null) {
            throw new IllegalArgumentException(
                    "Custom dates can only be used with CUSTOM period.");
        }
    }

    private MonthlySummaryResponse toMonthlyResponse(
            MonthlySummaryProjection projection) {

        BigDecimal income = safe(projection.getIncome());
        BigDecimal expense = safe(projection.getExpense());

        return new MonthlySummaryResponse(
                projection.getYear(),
                projection.getMonth(),
                income,
                expense,
                income.subtract(expense));
    }

    private CategoryExpenseResponse toCategoryResponse(
            CategoryExpenseProjection projection) {

        return new CategoryExpenseResponse(
                projection.getCategoryId(),
                projection.getCategoryName(),
                safe(projection.getTotalExpense()));
    }

    private BigDecimal safe(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private record DateRange(
            LocalDate startDate,
            LocalDate endDate) {
    }

}