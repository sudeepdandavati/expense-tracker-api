package com.expensetracker.mysql;

import java.util.Locale;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Runs before Hibernate starts. Refuses any datasource other than the approved
 * isolated integration schema.
 */
public class MySqlIntegrationSafetyInitializer
		implements ApplicationContextInitializer<ConfigurableApplicationContext> {

	static final String APPROVED_URL = "jdbc:mysql://localhost:3307/expense_tracker_auth_it";

	static final String APPROVED_DATABASE = "expense_tracker_auth_it";

	@Override
	public void initialize(ConfigurableApplicationContext applicationContext) {
		assertSafe(applicationContext.getEnvironment());
	}

	static void assertSafe(ConfigurableEnvironment environment) {
		if (!"true".equals(environment.getProperty("MYSQL_IT"))) {
			throw new IllegalStateException("MySQL integration tests require MYSQL_IT=true");
		}
		String url = environment.getProperty("spring.datasource.url");
		assertApprovedUrl(url);
		String ddl = environment.getProperty("spring.jpa.hibernate.ddl-auto", "update");
		if ("create".equalsIgnoreCase(ddl) || "create-drop".equalsIgnoreCase(ddl) || "drop".equalsIgnoreCase(ddl)) {
			throw new IllegalStateException("MySQL integration tests refuse destructive ddl-auto=" + ddl);
		}
		String driver = environment.getProperty("spring.datasource.driver-class-name", "");
		if (driver.toLowerCase(Locale.ROOT).contains("h2")) {
			throw new IllegalStateException("MySQL integration tests refuse an H2 driver");
		}
	}

	static void assertApprovedUrl(String url) {
		if (url == null || url.isBlank()) {
			throw new IllegalStateException("MySQL integration tests require DB_URL");
		}
		String withoutQuery = url.trim().split("\\?", 2)[0];
		int slash = withoutQuery.lastIndexOf('/');
		String database = slash >= 0 ? withoutQuery.substring(slash + 1) : "";
		if (!APPROVED_DATABASE.equals(database) || !withoutQuery.equals(APPROVED_URL)) {
			throw new IllegalStateException(
					"MySQL integration tests refuse any database other than " + APPROVED_DATABASE);
		}
	}

}
