package com.expensetracker.mysql;

import java.util.List;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Accepts only the isolated dashboard integration schema.
 */
public class MySqlDashboardIntegrationSafetyInitializer
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    static final String APPROVED_URL =
            "jdbc:mysql://localhost:3307/expense_tracker_dashboard_it";

    private static final MySqlIntegrationSafetySupport.Suite SUITE =
            new MySqlIntegrationSafetySupport.Suite(
                    "Dashboard MySQL integration tests",
                    "MYSQL_DASHBOARD_IT",
                    List.of(
                            "MYSQL_IT",
                            "MYSQL_CATEGORY_IT",
                            "MYSQL_TRANSACTION_IT"),
                    APPROVED_URL,
                    "expense_tracker_dashboard_it");

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        assertSafe(applicationContext.getEnvironment());
    }

    static void assertSafe(ConfigurableEnvironment environment) {
        MySqlIntegrationSafetySupport.assertSafe(environment, SUITE);
    }

    static void assertApprovedUrl(String url) {
        MySqlIntegrationSafetySupport.assertApprovedUrl(url, SUITE);
    }
}