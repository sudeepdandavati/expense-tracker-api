package com.expensetracker.repository.dashboard;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;

public interface DashboardRepository extends Repository<Transaction, Long> {

    /**
     * Returns owner-scoped income and expense totals.
     * Returns zero totals when the user has no transactions in the period.
     */
    @Query("""
            SELECT
                COALESCE(SUM(
                    CASE WHEN t.type = :incomeType
                    THEN t.amount ELSE 0 END
                ), 0) AS totalIncome,

                COALESCE(SUM(
                    CASE WHEN t.type = :expenseType
                    THEN t.amount ELSE 0 END
                ), 0) AS totalExpenses

            FROM Transaction t
            WHERE t.user.id = :userId
              AND t.category.user.id = :userId
              AND t.transactionDate BETWEEN :startDate AND :endDate
            """)
    DashboardTotalsProjection findFinancialTotals(
            @Param("userId") Long userId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("incomeType") TransactionType incomeType,
            @Param("expenseType") TransactionType expenseType
    );

    /**
     * Returns monthly income and expense totals.
     * Months without transactions are not included.
     */
    @Query("""
            SELECT
                YEAR(t.transactionDate) AS year,
                MONTH(t.transactionDate) AS month,

                COALESCE(SUM(
                    CASE WHEN t.type = :incomeType
                    THEN t.amount ELSE 0 END
                ), 0) AS income,

                COALESCE(SUM(
                    CASE WHEN t.type = :expenseType
                    THEN t.amount ELSE 0 END
                ), 0) AS expense

            FROM Transaction t
            WHERE t.user.id = :userId
              AND t.category.user.id = :userId
              AND t.transactionDate BETWEEN :startDate AND :endDate

            GROUP BY
                YEAR(t.transactionDate),
                MONTH(t.transactionDate)

            ORDER BY
                YEAR(t.transactionDate) ASC,
                MONTH(t.transactionDate) ASC
            """)
    List<MonthlySummaryProjection> findMonthlySummary(
            @Param("userId") Long userId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("incomeType") TransactionType incomeType,
            @Param("expenseType") TransactionType expenseType
    );

    /**
     * Returns owner-scoped expense totals grouped by category.
     */
    @Query("""
            SELECT
                c.id AS categoryId,
                c.name AS categoryName,
                SUM(t.amount) AS totalExpense

            FROM Transaction t
            JOIN t.category c

            WHERE t.user.id = :userId
              AND c.user.id = :userId
              AND t.type = :expenseType
              AND t.transactionDate BETWEEN :startDate AND :endDate

            GROUP BY c.id, c.name

            ORDER BY SUM(t.amount) DESC, c.name ASC
            """)
    List<CategoryExpenseProjection> findCategoryExpenses(
            @Param("userId") Long userId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("expenseType") TransactionType expenseType
    );

    /**
     * Returns the most recent owner-scoped transactions.
     * Category is fetched to support dashboard response mapping.
     */
    @EntityGraph(attributePaths = "category")
    @Query("""
            SELECT t
            FROM Transaction t
            WHERE t.user.id = :userId
              AND t.category.user.id = :userId
            ORDER BY
                t.transactionDate DESC,
                t.id DESC
            """)
    List<Transaction> findRecentTransactions(
            @Param("userId") Long userId,
            Pageable pageable
    );

}
