package com.expensetracker.repository.dashboard;

import java.math.BigDecimal;

public interface CategoryExpenseProjection {

    Long getCategoryId();

    String getCategoryName();

    BigDecimal getTotalExpense();
}