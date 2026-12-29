package com.expensetracker.mysql;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

class MySqlDashboardIntegrationSafetyInitializerTest {

    @Test
    void approvedDashboardDatabaseIsAccepted() {
        assertThatCode(() ->
                MySqlDashboardIntegrationSafetyInitializer.assertSafe(
                        approvedEnvironment("update")))
                .doesNotThrowAnyException();
    }

    @Test
    void missingActivationFlagIsRejected() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("spring.datasource.url",
                        MySqlDashboardIntegrationSafetyInitializer.APPROVED_URL)
                .withProperty("spring.datasource.driver-class-name",
                        "com.mysql.cj.jdbc.Driver")
                .withProperty("spring.jpa.hibernate.ddl-auto", "update")
                .withProperty("spring.sql.init.mode", "never");

        assertThatThrownBy(() ->
                MySqlDashboardIntegrationSafetyInitializer.assertSafe(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MYSQL_DASHBOARD_IT=true");
    }

    @Test
    void falseActivationFlagIsRejected() {
        MockEnvironment environment = approvedEnvironment("update");
        environment.setProperty("MYSQL_DASHBOARD_IT", "false");

        assertThatThrownBy(() ->
                MySqlDashboardIntegrationSafetyInitializer.assertSafe(environment))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "MYSQL_IT",
        "MYSQL_CATEGORY_IT",
        "MYSQL_TRANSACTION_IT"
    })
    void otherIntegrationSuitesCannotRunSimultaneously(String flag) {
        MockEnvironment environment = approvedEnvironment("update");
        environment.setProperty(flag, "true");

        assertThatThrownBy(() ->
                MySqlDashboardIntegrationSafetyInitializer.assertSafe(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(flag + "=true");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "jdbc:mysql://localhost:3307/expense_tracker",
        "jdbc:mysql://localhost:3307/expense_tracker_auth_it",
        "jdbc:mysql://localhost:3307/expense_tracker_category_it",
        "jdbc:mysql://localhost:3307/expense_tracker_transaction_it",
        "jdbc:mysql://localhost:3306/expense_tracker_dashboard_it",
        "jdbc:mysql://example.com:3307/expense_tracker_dashboard_it"
    })
    void unapprovedDatabaseUrlsAreRejected(String url) {
        assertThatThrownBy(() ->
                MySqlDashboardIntegrationSafetyInitializer.assertApprovedUrl(url))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void h2DatabaseIsRejected() {
        assertThatThrownBy(() ->
                MySqlDashboardIntegrationSafetyInitializer.assertApprovedUrl(
                        "jdbc:h2:mem:expense_tracker_dashboard_it"))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "create",
        "create-drop",
        "drop",
        "drop-and-create"
    })
    void destructiveDdlModesAreRejected(String ddl) {
        assertThatThrownBy(() ->
                MySqlDashboardIntegrationSafetyInitializer.assertSafe(
                        approvedEnvironment(ddl)))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "update",
        "validate",
        "none"
    })
    void safeDdlModesAreAccepted(String ddl) {
        assertThatCode(() ->
                MySqlDashboardIntegrationSafetyInitializer.assertSafe(
                        approvedEnvironment(ddl)))
                .doesNotThrowAnyException();
    }

    @Test
    void conflictingDriverIsRejected() {
        MockEnvironment environment = approvedEnvironment("update");
        environment.setProperty(
                "spring.datasource.driver-class-name", "org.h2.Driver");

        assertThatThrownBy(() ->
                MySqlDashboardIntegrationSafetyInitializer.assertSafe(environment))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void sqlInitializationIsRejected() {
        MockEnvironment environment = approvedEnvironment("update");
        environment.setProperty("spring.sql.init.mode", "always");

        assertThatThrownBy(() ->
                MySqlDashboardIntegrationSafetyInitializer.assertSafe(environment))
                .isInstanceOf(IllegalStateException.class);
    }

    private static MockEnvironment approvedEnvironment(String ddl) {
        return new MockEnvironment()
                .withProperty("MYSQL_DASHBOARD_IT", "true")
                .withProperty(
                        "spring.datasource.url",
                        MySqlDashboardIntegrationSafetyInitializer.APPROVED_URL)
                .withProperty(
                        "spring.datasource.driver-class-name",
                        "com.mysql.cj.jdbc.Driver")
                .withProperty("spring.jpa.hibernate.ddl-auto", ddl)
                .withProperty("spring.sql.init.mode", "never");
    }
}