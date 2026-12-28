package com.expensetracker.mysql;

import java.util.List;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Runs before datasource and Hibernate startup. Accepts only the isolated
 * authentication integration schema and non-destructive schema settings.
 *
 * <p>The supported boundary is the Spring {@code Environment}: direct property
 * lookup plus Spring Boot relaxed binding. An approved
 * {@code spring.datasource.url} is not enough when another supported property
 * can replace that URL. Custom {@code DataSource} beans,
 * {@code JdbcConnectionDetails} beans, and datasource objects built in code are
 * outside this boundary and are not inspected.
 */
public class MySqlIntegrationSafetyInitializer
		implements ApplicationContextInitializer<ConfigurableApplicationContext> {

	static final String APPROVED_URL = "jdbc:mysql://localhost:3307/expense_tracker_auth_it";

	static final String APPROVED_DATABASE = "expense_tracker_auth_it";

	private static final MySqlIntegrationSafetySupport.Suite SUITE = new MySqlIntegrationSafetySupport.Suite(
			"MySQL integration tests",
			"MYSQL_IT",
			List.of("MYSQL_CATEGORY_IT", "MYSQL_TRANSACTION_IT"),
			APPROVED_URL,
			APPROVED_DATABASE);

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
