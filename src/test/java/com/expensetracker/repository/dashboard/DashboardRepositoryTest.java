package com.expensetracker.repository.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import com.expensetracker.entity.Category;
import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;
import com.expensetracker.repository.CategoryRepository;
import com.expensetracker.repository.UserRepository;

@DataJpaTest
@ActiveProfiles("test")
class DashboardRepositoryTest {

    @Autowired
    private DashboardRepository dashboardRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TestEntityManager entityManager;

    private User owner;
    private User otherUser;

    private Category salary;
    private Category food;
    private Category transport;
    private Category otherUserFood;

    @BeforeEach
    void setUp() {
        owner = userRepository.save(
                new User("Dashboard Owner", "dashboard-owner@example.com", "secret"));

        otherUser = userRepository.save(
                new User("Other Owner", "dashboard-other@example.com", "secret"));

        entityManager.flush();

        salary = categoryRepository.save(
                new Category("Salary", TransactionType.INCOME, owner));

        food = categoryRepository.save(
                new Category("Food", TransactionType.EXPENSE, owner));

        transport = categoryRepository.save(
                new Category("Transport", TransactionType.EXPENSE, owner));

        otherUserFood = categoryRepository.save(
                new Category("Food", TransactionType.EXPENSE, otherUser));

        entityManager.flush();
    }

    @Test
    void findFinancialTotals_returnsCorrectOwnerScopedTotals() {

        save("50000.00", TransactionType.INCOME, "2026-01-01", owner, salary);
        save("3000.00", TransactionType.EXPENSE, "2026-01-05", owner, food);
        save("1000.00", TransactionType.EXPENSE, "2026-01-10", owner, transport);

        save("90000.00", TransactionType.INCOME, "2026-01-05", otherUser,
                categoryForOtherUser());

        entityManager.flush();
        entityManager.clear();

        DashboardTotalsProjection result =
                dashboardRepository.findFinancialTotals(
                        owner.getId(),
                        date("2026-01-01"),
                        date("2026-01-31"),
                        TransactionType.INCOME,
                        TransactionType.EXPENSE);

        assertThat(result.getTotalIncome())
                .isEqualByComparingTo("50000.00");

        assertThat(result.getTotalExpenses())
                .isEqualByComparingTo("4000.00");
    }

    @Test
    void findFinancialTotals_returnsZeroForEmptyPeriod() {

        entityManager.flush();
        entityManager.clear();

        DashboardTotalsProjection result =
                dashboardRepository.findFinancialTotals(
                        owner.getId(),
                        date("2026-01-01"),
                        date("2026-01-31"),
                        TransactionType.INCOME,
                        TransactionType.EXPENSE);

        assertThat(result.getTotalIncome())
                .isEqualByComparingTo(BigDecimal.ZERO);

        assertThat(result.getTotalExpenses())
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void findMonthlySummary_groupsTransactionsChronologically() {

        save("50000.00", TransactionType.INCOME, "2026-01-05", owner, salary);
        save("2000.00", TransactionType.EXPENSE, "2026-01-10", owner, food);

        save("60000.00", TransactionType.INCOME, "2026-02-05", owner, salary);
        save("3000.00", TransactionType.EXPENSE, "2026-02-15", owner, food);

        save("99999.00", TransactionType.INCOME, "2026-01-05", otherUser,
                categoryForOtherUser());

        entityManager.flush();
        entityManager.clear();

        List<MonthlySummaryProjection> results =
                dashboardRepository.findMonthlySummary(
                        owner.getId(),
                        date("2026-01-01"),
                        date("2026-02-28"),
                        TransactionType.INCOME,
                        TransactionType.EXPENSE);

        assertThat(results).hasSize(2);

        assertThat(results.get(0).getYear()).isEqualTo(2026);
        assertThat(results.get(0).getMonth()).isEqualTo(1);
        assertThat(results.get(0).getIncome())
                .isEqualByComparingTo("50000.00");
        assertThat(results.get(0).getExpense())
                .isEqualByComparingTo("2000.00");

        assertThat(results.get(1).getMonth()).isEqualTo(2);
        assertThat(results.get(1).getIncome())
                .isEqualByComparingTo("60000.00");
    }

    @Test
    void findCategoryExpenses_returnsExpensesInDescendingOrder() {

        save("1000.00", TransactionType.EXPENSE, "2026-01-05", owner, food);
        save("3000.00", TransactionType.EXPENSE, "2026-01-10", owner, food);
        save("2000.00", TransactionType.EXPENSE, "2026-01-15", owner, transport);

        save("50000.00", TransactionType.EXPENSE, "2026-01-10",
                otherUser, categoryForOtherUser());

        entityManager.flush();
        entityManager.clear();

        List<CategoryExpenseProjection> results =
                dashboardRepository.findCategoryExpenses(
                        owner.getId(),
                        date("2026-01-01"),
                        date("2026-01-31"),
                        TransactionType.EXPENSE);

        assertThat(results).hasSize(2);

        assertThat(results.get(0).getCategoryName()).isEqualTo("Food");
        assertThat(results.get(0).getTotalExpense())
                .isEqualByComparingTo("4000.00");

        assertThat(results.get(1).getCategoryName()).isEqualTo("Transport");
        assertThat(results.get(1).getTotalExpense())
                .isEqualByComparingTo("2000.00");
    }

    @Test
    void findRecentTransactions_returnsNewestFirstWithLimit() {

        save("1000.00", TransactionType.EXPENSE, "2026-01-01", owner, food);
        save("2000.00", TransactionType.EXPENSE, "2026-01-02", owner, food);
        save("3000.00", TransactionType.EXPENSE, "2026-01-03", owner, transport);

        save("9000.00", TransactionType.EXPENSE, "2026-01-04",
                otherUser, categoryForOtherUser());

        entityManager.flush();
        entityManager.clear();

        List<Transaction> results =
                dashboardRepository.findRecentTransactions(
                        owner.getId(), PageRequest.of(0, 2));

        assertThat(results).hasSize(2);

        assertThat(results.get(0).getAmount())
                .isEqualByComparingTo("3000.00");

        assertThat(results.get(1).getAmount())
                .isEqualByComparingTo("2000.00");

        assertThat(results)
                .allMatch(t -> t.getUser().getId().equals(owner.getId()));
    }

    @Test
    void dashboardQueries_includeBothDateBoundaries() {

        save("100.00", TransactionType.EXPENSE, "2026-01-01", owner, food);
        save("200.00", TransactionType.EXPENSE, "2026-01-31", owner, food);
        save("300.00", TransactionType.EXPENSE, "2026-02-01", owner, food);

        entityManager.flush();
        entityManager.clear();

        DashboardTotalsProjection result =
                dashboardRepository.findFinancialTotals(
                        owner.getId(),
                        date("2026-01-01"),
                        date("2026-01-31"),
                        TransactionType.INCOME,
                        TransactionType.EXPENSE);

        assertThat(result.getTotalExpenses())
                .isEqualByComparingTo("300.00");
    }

    private void save(
            String amount,
            TransactionType type,
            String transactionDate,
            User user,
            Category category) {

        entityManager.persist(
                new Transaction(
                        new BigDecimal(amount),
                        type,
                        date(transactionDate),
                        user,
                        category));
    }

    private LocalDate date(String value) {
        return LocalDate.parse(value);
    }

    private Category categoryForOtherUser() {
        return otherUserFood;
    }
}
