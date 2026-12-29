package com.expensetracker.repository.dashboard;

import java.math.BigDecimal;

public interface DashboardTotalsProjection {

    BigDecimal getTotalIncome();

    BigDecimal getTotalExpenses();
}