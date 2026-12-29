package com.expensetracker.mysql;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Connection;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.expensetracker.dto.request.CategoryCreateRequest;
import com.expensetracker.dto.request.DashboardPeriod;
import com.expensetracker.dto.request.TransactionRequest;
import com.expensetracker.dto.response.DashboardResponse;
import com.expensetracker.entity.Role;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.entity.User;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.service.CategoryService;
import com.expensetracker.service.DashboardService;
import com.expensetracker.service.TransactionService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("mysql-dashboard-it")
@ContextConfiguration(
        initializers = MySqlDashboardIntegrationSafetyInitializer.class)
@EnabledIfEnvironmentVariable(
        named = "MYSQL_DASHBOARD_IT",
        matches = "true")
class DashboardMySqlIntegrationTest {

    private static final String APPROVED_DATABASE =
            "expense_tracker_dashboard_it";

    private static final String EMAIL_PREFIX =
            "phase6-dashboard-it-";

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private Clock clock;

    private TransactionTemplate transactionTemplate;

    private final List<Fixture> fixtures = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        transactionTemplate = new TransactionTemplate(transactionManager);
        requireApprovedDatabase();
    }

    @AfterEach
    void deleteFixtures() throws Exception {
        requireApprovedDatabase();

        List<Fixture> pending = List.copyOf(fixtures);

        transactionTemplate.executeWithoutResult(status -> {
            for (Fixture fixture : pending) {
                jdbcTemplate.update(
                        "DELETE FROM transactions WHERE user_id = ?",
                        fixture.userId());

                jdbcTemplate.update(
                        "DELETE FROM categories WHERE user_id = ?",
                        fixture.userId());

                User user = userRepository
                        .findByEmail(fixture.email())
                        .orElse(null);

                if (user != null) {
                    userRepository.delete(user);
                }
            }
        });

        fixtures.clear();
    }

    @Test
    void dashboardAggregatesInclusiveCustomRangeAndIsolatesOwners() {

        LocalDate today = LocalDate.now(clock);
        LocalDate start = today.minusDays(10);

        Fixture owner = persistOwner();
        Fixture other = persistOwner();

        create(owner, "50000.00", TransactionType.INCOME,
                owner.salaryId(), start, "Salary");

        create(owner, "1000.00", TransactionType.EXPENSE,
                owner.foodId(), today, "Food");

        create(owner, "250.00", TransactionType.EXPENSE,
                owner.travelId(), today.minusDays(1), "Travel");

        create(owner, "9000.00", TransactionType.EXPENSE,
                owner.foodId(), start.minusDays(1), "Outside range");

        create(other, "999999.00", TransactionType.INCOME,
                other.salaryId(), today, "Other owner");

        DashboardResponse response = dashboardService.getDashboard(
                owner.userId(),
                DashboardPeriod.CUSTOM,
                start,
                today);

        assertThat(response.startDate()).isEqualTo(start);
        assertThat(response.endDate()).isEqualTo(today);

        assertThat(response.summary().totalIncome())
                .isEqualByComparingTo("50000.00");

        assertThat(response.summary().totalExpenses())
                .isEqualByComparingTo("1250.00");

        assertThat(response.summary().netBalance())
                .isEqualByComparingTo("48750.00");

        assertThat(response.categoryExpenses()).hasSize(2);

        assertThat(response.categoryExpenses().get(0).categoryName())
                .isEqualTo("Food");

        assertThat(response.categoryExpenses().get(0).totalExpense())
                .isEqualByComparingTo("1000.00");

        assertThat(response.categoryExpenses().get(1).categoryName())
                .isEqualTo("Travel");

        assertThat(response.categoryExpenses().get(1).totalExpense())
                .isEqualByComparingTo("250.00");

        BigDecimal monthlyIncome = response.monthlySummaries()
                .stream()
                .map(item -> item.income())
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal monthlyExpense = response.monthlySummaries()
                .stream()
                .map(item -> item.expense())
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(monthlyIncome).isEqualByComparingTo("50000.00");
        assertThat(monthlyExpense).isEqualByComparingTo("1250.00");

        assertThat(response.recentTransactions()).hasSize(4);

        assertThat(response.recentTransactions())
                .extracting(item -> item.description())
                .containsExactly(
                        "Food",
                        "Travel",
                        "Salary",
                        "Outside range");
    }

    @Test
    void emptyDashboardReturnsZeroTotalsAndEmptyCollections() {

        Fixture owner = persistOwner();

        LocalDate today = LocalDate.now(clock);

        DashboardResponse response = dashboardService.getDashboard(
                owner.userId(),
                DashboardPeriod.CUSTOM,
                today.minusDays(7),
                today);

        assertThat(response.summary().totalIncome())
                .isEqualByComparingTo(BigDecimal.ZERO);

        assertThat(response.summary().totalExpenses())
                .isEqualByComparingTo(BigDecimal.ZERO);

        assertThat(response.summary().netBalance())
                .isEqualByComparingTo(BigDecimal.ZERO);

        assertThat(response.monthlySummaries()).isEmpty();
        assertThat(response.categoryExpenses()).isEmpty();
        assertThat(response.recentTransactions()).isEmpty();
    }

    private Fixture persistOwner() {

        String email = EMAIL_PREFIX
                + UUID.randomUUID()
                + "@example.com";

        Long userId = userRepository.saveAndFlush(
                new User(
                        "Dashboard Owner",
                        email,
                        passwordEncoder.encode("Password1!"),
                        Role.USER))
                .getId();

        Fixture fixture = new Fixture(email, userId, null, null, null);
        fixtures.add(fixture);

        Long foodId = categoryService.createCategory(
                email,
                new CategoryCreateRequest(
                        "Food", TransactionType.EXPENSE, null))
                .id();

        Long travelId = categoryService.createCategory(
                email,
                new CategoryCreateRequest(
                        "Travel", TransactionType.EXPENSE, null))
                .id();

        Long salaryId = categoryService.createCategory(
                email,
                new CategoryCreateRequest(
                        "Salary", TransactionType.INCOME, null))
                .id();

        Fixture completed = new Fixture(
                email, userId, foodId, travelId, salaryId);

        fixtures.set(fixtures.size() - 1, completed);

        return completed;
    }

    private void create(
            Fixture owner,
            String amount,
            TransactionType type,
            Long categoryId,
            LocalDate date,
            String description) {

        transactionService.createTransaction(
                owner.email(),
                new TransactionRequest(
                        new BigDecimal(amount),
                        type,
                        description,
                        date,
                        categoryId));
    }

    private void requireApprovedDatabase() throws Exception {

        try (Connection connection = dataSource.getConnection()) {

            MySqlDashboardIntegrationSafetyInitializer.assertApprovedUrl(
                    connection.getMetaData().getURL());

            assertThat(connection.getMetaData().getDatabaseProductName())
                    .containsIgnoringCase("MySQL");

            assertThat(connection.getCatalog())
                    .isEqualTo(APPROVED_DATABASE);

            String selected = jdbcTemplate.queryForObject(
                    "SELECT DATABASE()", String.class);

            assertThat(selected).isEqualTo(APPROVED_DATABASE);
        }
    }

    private record Fixture(
            String email,
            Long userId,
            Long foodId,
            Long travelId,
            Long salaryId) {
    }
}