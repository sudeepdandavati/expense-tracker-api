package com.expensetracker.dto.response;

import java.math.BigDecimal;

public record MonthlySummaryResponse(

        Integer year,

        Integer month,

        BigDecimal income,

        BigDecimal expense,

        BigDecimal netBalance

) {
}