package com.expensetracker.dto.response;

import java.math.BigDecimal;

public record CategoryExpenseResponse(

        Long categoryId,

        String categoryName,

        BigDecimal totalExpense

) {
}