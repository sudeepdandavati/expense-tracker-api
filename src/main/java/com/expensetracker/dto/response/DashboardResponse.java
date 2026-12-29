package com.expensetracker.dto.response;

import java.time.LocalDate;
import java.util.List;

public record DashboardResponse(

        LocalDate startDate,

        LocalDate endDate,

        DashboardSummaryResponse summary,

        List<MonthlySummaryResponse> monthlySummaries,

        List<CategoryExpenseResponse> categoryExpenses,

        List<TransactionResponse> recentTransactions

) {

    public DashboardResponse {
        monthlySummaries = monthlySummaries == null
                ? List.of() : List.copyOf(monthlySummaries);

        categoryExpenses = categoryExpenses == null
                ? List.of() : List.copyOf(categoryExpenses);

        recentTransactions = recentTransactions == null
                ? List.of() : List.copyOf(recentTransactions);
    }
}