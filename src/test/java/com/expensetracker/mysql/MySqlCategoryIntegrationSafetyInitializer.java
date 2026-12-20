package com.expensetracker.mysql;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertyName;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;

/**
 * Runs before datasource and Hibernate startup. Accepts only the isolated
 * category integration schema and non-destructive schema settings.
 *
 * <p>The supported boundary is the Spring {@code Environment}: direct property
 * lookup plus Spring Boot relaxed binding through {@link Binder}. An approved
 * {@code spring.datasource.url} is not enough when another supported property
 * can replace that URL. Custom {@code DataSource} beans,
 * {@code JdbcConnectionDetails} beans, and datasource objects built in code are
 * outside this boundary and are not inspected.
 */
public class MySqlCategoryIntegrationSafetyInitializer
		implements ApplicationContextInitializer<ConfigurableApplicationContext> {

	static final String APPROVED_URL = "jdbc:mysql://localhost:3307/expense_tracker_category_it";

	private static final String MYSQL_DRIVER = "com.mysql.cj.jdbc.Driver";

	private static final Set<String> SAFE_DDL = Set.of("update", "validate", "none");

	/**
	 * Properties that can select a different connection than
	 * {@code spring.datasource.url}. Any non-blank value is rejected.
	 * Canonical kebab-case names also match relaxed aliases such as
	 * {@code jdbcUrl}.
	 */
	private static final List<String> REJECTED_DATASOURCE_OVERRIDES = List.of(
			"spring.datasource.jdbc-url",
			"spring.datasource.jndi-name",
			"spring.datasource.type",
			"spring.datasource.hikari.jdbc-url",
			"spring.datasource.hikari.data-source-class-name",
			"spring.datasource.hikari.data-source-jndi",
			"spring.datasource.xa.data-source-class-name",
			"spring.jpa.properties.hibernate.connection.url",
			"spring.jpa.properties.hibernate.connection.datasource",
			"spring.jpa.properties.jakarta.persistence.jdbc.url",
			"spring.jpa.properties.jakarta.persistence.jta-data-source",
			"spring.jpa.properties.jakarta.persistence.non-jta-data-source",
			"spring.jpa.properties.javax.persistence.jdbc.url",
			"spring.jpa.properties.javax.persistence.jta-data-source",
			"spring.jpa.properties.javax.persistence.non-jta-data-source");

	private static final List<String> REJECTED_SCHEMA_SOURCES = List.of(
			"spring.jpa.properties.jakarta.persistence.schema-generation.create-script-source",
			"spring.jpa.properties.jakarta.persistence.schema-generation.drop-script-source",
			"spring.jpa.properties.jakarta.persistence.schema-generation.sql-load-script-source",
			"spring.jpa.properties.jakarta.persistence.schema-generation.scripts.create-target",
			"spring.jpa.properties.jakarta.persistence.schema-generation.scripts.drop-target");

	@Override
	public void initialize(ConfigurableApplicationContext applicationContext) {
		assertSafe(applicationContext.getEnvironment());
	}

	static void assertSafe(ConfigurableEnvironment environment) {
		if (!"true".equals(environment.getProperty("MYSQL_CATEGORY_IT"))) {
			throw new IllegalStateException("Category MySQL integration tests require MYSQL_CATEGORY_IT=true");
		}
		if ("true".equals(environment.getProperty("MYSQL_IT"))) {
			throw new IllegalStateException(
					"Category MySQL integration tests refuse simultaneous MYSQL_IT=true");
		}
		assertApprovedUrl(environment.getProperty("spring.datasource.url"));
		assertDriver(environment);
		assertSafeDdl(environment.getProperty("spring.jpa.hibernate.ddl-auto"), "spring.jpa.hibernate.ddl-auto");
		assertSafeDdl(firstConfigured(environment, "spring.jpa.properties.hibernate.hbm2ddl.auto"),
				"hibernate.hbm2ddl.auto");
		assertSchemaAction(firstConfigured(environment,
				"spring.jpa.properties.jakarta.persistence.schema-generation.database.action"));
		assertSchemaAction(firstConfigured(environment,
				"spring.jpa.properties.jakarta.persistence.schema-generation.scripts.action"));
		assertSqlInit(environment);
		if ("true".equalsIgnoreCase(firstConfigured(environment, "spring.jpa.generate-ddl"))) {
			throw new IllegalStateException("Category MySQL integration tests refuse spring.jpa.generate-ddl=true");
		}
		assertNoAlternateDatasource(environment);
		assertNoSchemaSources(environment);
	}

	static void assertApprovedUrl(String url) {
		if (url == null || url.isBlank()) {
			throw new IllegalStateException("Category MySQL integration tests require DB_URL");
		}
		String candidate = url.trim();
		if (candidate.indexOf('?') >= 0 || candidate.indexOf('#') >= 0) {
			throw new IllegalStateException("Category MySQL integration tests refuse datasource URL parameters");
		}
		if (!APPROVED_URL.equals(candidate)) {
			throw new IllegalStateException(
					"Category MySQL integration tests refuse any database other than expense_tracker_category_it");
		}
	}

	private static void assertDriver(ConfigurableEnvironment environment) {
		String driver = firstConfigured(environment, "spring.datasource.driver-class-name");
		if (driver == null || driver.isBlank()) {
			return;
		}
		if (!MYSQL_DRIVER.equals(driver.trim())) {
			throw new IllegalStateException("Category MySQL integration tests refuse a conflicting JDBC driver");
		}
	}

	private static void assertNoAlternateDatasource(ConfigurableEnvironment environment) {
		for (String property : REJECTED_DATASOURCE_OVERRIDES) {
			if (isConfigured(environment, property)) {
				throw new IllegalStateException(
						"Category MySQL integration tests refuse " + property);
			}
		}
		if (isMapConfigured(environment, "spring.datasource.hikari.data-source-properties")) {
			throw new IllegalStateException(
					"Category MySQL integration tests refuse spring.datasource.hikari.data-source-properties");
		}
		if (isMapConfigured(environment, "spring.datasource.xa.properties")) {
			throw new IllegalStateException(
					"Category MySQL integration tests refuse spring.datasource.xa.properties");
		}
	}

	private static void assertNoSchemaSources(ConfigurableEnvironment environment) {
		for (String property : REJECTED_SCHEMA_SOURCES) {
			if (isConfigured(environment, property)) {
				throw new IllegalStateException(
						"Category MySQL integration tests refuse " + property);
			}
		}
		// Hibernate's import_files name is not a valid relaxed-binding token.
		String importFiles = "spring.jpa.properties.hibernate.hbm2ddl.import_files";
		if (hasText(environment.getProperty(importFiles))) {
			throw new IllegalStateException(
					"Category MySQL integration tests refuse " + importFiles);
		}
	}

	private static void assertSafeDdl(String ddl, String propertyName) {
		if (ddl == null || ddl.isBlank()) {
			if ("spring.jpa.hibernate.ddl-auto".equals(propertyName)) {
				throw new IllegalStateException("Category MySQL integration tests refuse an unknown ddl-auto setting");
			}
			return;
		}
		String normalized = ddl.trim().toLowerCase(Locale.ROOT);
		if (!SAFE_DDL.contains(normalized)) {
			throw new IllegalStateException(
					"Category MySQL integration tests refuse unsafe " + propertyName);
		}
	}

	private static void assertSchemaAction(String action) {
		if (action == null || action.isBlank()) {
			return;
		}
		if (!"none".equalsIgnoreCase(action.trim())) {
			throw new IllegalStateException(
					"Category MySQL integration tests refuse a destructive schema-generation action");
		}
	}

	private static void assertSqlInit(ConfigurableEnvironment environment) {
		String mode = firstConfigured(environment, "spring.sql.init.mode");
		if (mode != null && !mode.isBlank() && !"never".equalsIgnoreCase(mode.trim())) {
			throw new IllegalStateException("Category MySQL integration tests refuse SQL initialization");
		}
		if (hasScriptLocation(environment, "spring.sql.init.schema-locations")
				|| hasScriptLocation(environment, "spring.sql.init.data-locations")) {
			throw new IllegalStateException("Category MySQL integration tests refuse SQL initialization scripts");
		}
	}

	private static boolean hasScriptLocation(ConfigurableEnvironment environment, String property) {
		if (binder(environment).bind(property, Bindable.listOf(String.class))
				.map(values -> values.stream().anyMatch(MySqlCategoryIntegrationSafetyInitializer::hasText))
				.orElse(false)) {
			return true;
		}
		String indexedPrefix = property + "[";
		for (PropertySource<?> source : environment.getPropertySources()) {
			if (!(source instanceof EnumerablePropertySource<?> enumerable)) {
				continue;
			}
			for (String name : enumerable.getPropertyNames()) {
				String normalized = normalize(name);
				if (normalized == null) {
					continue;
				}
				if (normalized.equals(property) || normalized.startsWith(indexedPrefix)) {
					Object value = source.getProperty(name);
					if (value != null && hasText(value.toString())) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static boolean isConfigured(ConfigurableEnvironment environment, String property) {
		return hasText(firstConfigured(environment, property));
	}

	private static boolean isMapConfigured(ConfigurableEnvironment environment, String property) {
		return binder(environment).bind(property, Bindable.mapOf(String.class, String.class))
				.map(values -> values.values().stream().anyMatch(MySqlCategoryIntegrationSafetyInitializer::hasText))
				.orElse(false);
	}

	private static String firstConfigured(ConfigurableEnvironment environment, String property) {
		String direct = environment.getProperty(property);
		if (hasText(direct)) {
			return direct;
		}
		return binder(environment).bind(property, Bindable.of(String.class)).orElse(null);
	}

	private static Binder binder(ConfigurableEnvironment environment) {
		return Binder.get(environment);
	}

	private static String normalize(String propertyName) {
		try {
			return ConfigurationPropertyName.adapt(propertyName, '.').toString();
		}
		catch (RuntimeException ex) {
			return null;
		}
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}

}
