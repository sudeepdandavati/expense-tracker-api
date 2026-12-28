package com.expensetracker.mysql;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

class MySqlIntegrationSafetyInitializerTest {

	@Test
	void approvedAuthenticationIntegrationConfigurationIsAccepted() {
		assertThatCode(() -> MySqlIntegrationSafetyInitializer.assertSafe(approvedEnvironment("update")))
				.doesNotThrowAnyException();
	}

	@Test
	void missingActivationFlagIsRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("MYSQL_IT", "false");

		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(new MockEnvironment()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_IT=true");
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_IT=true");
	}

	@Test
	void simultaneousCategoryOrTransactionActivationIsRejected() {
		MockEnvironment category = approvedEnvironment("update");
		category.setProperty("MYSQL_CATEGORY_IT", "true");
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(category))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_CATEGORY_IT=true");

		MockEnvironment transaction = approvedEnvironment("update");
		transaction.setProperty("MYSQL_TRANSACTION_IT", "true");
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(transaction))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_TRANSACTION_IT=true");

		MockEnvironment allFlags = approvedEnvironment("update");
		allFlags.setProperty("MYSQL_CATEGORY_IT", "true");
		allFlags.setProperty("MYSQL_TRANSACTION_IT", "true");
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(allFlags))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_CATEGORY_IT=true");
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "   " })
	void missingOrBlankDatasourceUrlIsRejected(String url) {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("spring.datasource.url", url == null ? "" : url);

		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("DB_URL");
	}

	@ParameterizedTest
	@CsvSource({
			"jdbc:mysql://localhost:3307/expense_tracker",
			"jdbc:mysql://localhost:3307/expense_tracker_phase2",
			"jdbc:mysql://localhost:3307/expense_tracker_auth_manual",
			"jdbc:mysql://localhost:3307/expense_tracker_category_it",
			"jdbc:mysql://localhost:3307/expense_tracker_transaction_it",
			"jdbc:mysql://localhost:3307/expense_tracker_transaction_manual",
			"jdbc:mysql://db.example.com:3307/expense_tracker_auth_it",
			"jdbc:mysql://localhost:3306/expense_tracker_auth_it",
			"jdbc:h2:mem:expense_tracker_auth_it",
			"jdbc:mysql://localhost:3307/expense_tracker_auth_it?serverTimezone=UTC",
			"jdbc:mysql://localhost:3307/expense_tracker_auth_it#fragment",
			"jdbc:mariadb://localhost:3307/expense_tracker_auth_it"
	})
	void unapprovedAuthenticationUrlsAreRejected(String url) {
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertApprovedUrl(url))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageNotContaining(url)
				.hasMessageNotContaining("secret");
	}

	@Test
	void trailingWhitespaceOnApprovedUrlIsRejected() {
		String url = MySqlIntegrationSafetyInitializer.APPROVED_URL + " ";
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertApprovedUrl(url))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("expense_tracker_auth_it")
				.hasMessageNotContaining(url);
	}

	@ParameterizedTest
	@ValueSource(strings = { "update", "validate", "none" })
	void safeDdlModesAreAccepted(String ddl) {
		assertThatCode(() -> MySqlIntegrationSafetyInitializer.assertSafe(approvedEnvironment(ddl)))
				.doesNotThrowAnyException();
	}

	@ParameterizedTest
	@ValueSource(strings = { "create", "create-drop", "drop", "migrate", "unknown" })
	void unsafeOrUnknownDdlModesAreRejected(String ddl) {
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(approvedEnvironment(ddl)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("ddl-auto");
	}

	@Test
	void conflictingSchemaGenerationSqlInitializationAndDriverAreRejected() {
		MockEnvironment schemaAction = approvedEnvironment("update");
		schemaAction.setProperty(
				"spring.jpa.properties.jakarta.persistence.schema-generation.database.action", "drop");
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(schemaAction))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("schema-generation");

		MockEnvironment sqlAlways = approvedEnvironment("update");
		sqlAlways.setProperty("spring.sql.init.mode", "always");
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(sqlAlways))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("SQL initialization");

		MockEnvironment sqlEmbedded = approvedEnvironment("update");
		sqlEmbedded.setProperty("spring.sql.init.mode", "embedded");
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(sqlEmbedded))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("SQL initialization");

		MockEnvironment hbm2ddl = approvedEnvironment("update");
		hbm2ddl.setProperty("spring.jpa.properties.hibernate.hbm2ddl.auto", "create");
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(hbm2ddl))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("hbm2ddl.auto");

		MockEnvironment driver = approvedEnvironment("update");
		driver.setProperty("spring.datasource.driver-class-name", "org.h2.Driver");
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(driver))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("driver");
	}

	@ParameterizedTest
	@CsvSource({
			"spring.datasource.hikari.jdbc-url, jdbc:mysql://localhost:3307/expense_tracker, hikari.jdbc-url",
			"spring.datasource.hikari.jdbcUrl, jdbc:mysql://localhost:3307/expense_tracker, hikari.jdbc-url",
			"spring.datasource.jndi-name, java:comp/env/jdbc/auth, jndi-name",
			"spring.datasource.xa.data-source-class-name, com.example.XaDataSource, xa.data-source-class-name",
			"spring.jpa.properties.hibernate.connection.url, jdbc:mysql://localhost:3307/expense_tracker, hibernate.connection.url"
	})
	void alternateDatasourceConfigurationIsRejected(String property, String value, String messageFragment) {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty(property, value);

		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining(messageFragment)
				.hasMessageNotContaining(value);
	}

	@Test
	void nestedDatasourcePropertiesAndImportScriptsAreRejected() {
		MockEnvironment hikariProperties = approvedEnvironment("update");
		hikariProperties.setProperty("spring.datasource.hikari.data-source-properties.url",
				"jdbc:mysql://localhost:3307/expense_tracker_auth_manual");
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(hikariProperties))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("data-source-properties")
				.hasMessageNotContaining("expense_tracker_auth_manual");

		MockEnvironment importFiles = approvedEnvironment("update");
		importFiles.setProperty("spring.jpa.properties.hibernate.hbm2ddl.import_files", "classpath:import.sql");
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(importFiles))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("import_files")
				.hasMessageNotContaining("import.sql");
	}

	@Test
	void exceptionMessagesDoNotDiscloseDummyCredentials() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("spring.datasource.hikari.jdbc-url",
				"jdbc:mysql://dummy-user:dummy-password@localhost:3307/expense_tracker");

		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageNotContaining("dummy-user")
				.hasMessageNotContaining("dummy-password");
	}

	private static MockEnvironment approvedEnvironment(String ddl) {
		return new MockEnvironment()
				.withProperty("MYSQL_IT", "true")
				.withProperty("spring.datasource.url", MySqlIntegrationSafetyInitializer.APPROVED_URL)
				.withProperty("spring.datasource.driver-class-name", "com.mysql.cj.jdbc.Driver")
				.withProperty("spring.jpa.hibernate.ddl-auto", ddl)
				.withProperty("spring.sql.init.mode", "never");
	}

}
