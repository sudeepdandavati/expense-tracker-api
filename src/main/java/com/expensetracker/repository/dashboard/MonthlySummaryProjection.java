package com.expensetracker.repository.dashboard;

import java.math.BigDecimal;

public interface MonthlySummaryProjection {

    Integer getYear();

    Integer getMonth();

    BigDecimal getIncome();

    BigDecimal getExpense();
}