package com.expensetracker.dto.response;

import java.math.BigDecimal;

public record DashboardSummaryResponse(

        BigDecimal totalIncome,

        BigDecimal totalExpenses,

        BigDecimal netBalance

) {
}