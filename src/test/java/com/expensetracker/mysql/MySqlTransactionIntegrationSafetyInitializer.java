package com.expensetracker.mysql;

import java.util.List;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Runs before datasource and Hibernate startup. Accepts only the isolated
 * transaction integration schema and non-destructive schema settings.
 *
 * <p>The supported boundary is the Spring {@code Environment}: direct property
 * lookup plus Spring Boot relaxed binding. An approved
 * {@code spring.datasource.url} is not enough when another supported property
 * can replace that URL. Custom {@code DataSource} beans,
 * {@code JdbcConnectionDetails} beans, and datasource objects built in code are
 * outside this boundary and are not inspected.
 */
public class MySqlTransactionIntegrationSafetyInitializer
		implements ApplicationContextInitializer<ConfigurableApplicationContext> {

	static final String APPROVED_URL = "jdbc:mysql://localhost:3307/expense_tracker_transaction_it";

	private static final MySqlIntegrationSafetySupport.Suite SUITE = new MySqlIntegrationSafetySupport.Suite(
			"Transaction MySQL integration tests",
			"MYSQL_TRANSACTION_IT",
			List.of("MYSQL_IT", "MYSQL_CATEGORY_IT"),
			APPROVED_URL,
			"expense_tracker_transaction_it");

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
