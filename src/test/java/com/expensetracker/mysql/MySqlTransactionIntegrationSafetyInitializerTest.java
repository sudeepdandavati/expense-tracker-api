package com.expensetracker.mysql;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

class MySqlTransactionIntegrationSafetyInitializerTest {

	@Test
	void approvedTransactionIntegrationUrlIsAccepted() {
		assertThatCode(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(approvedEnvironment("update")))
				.doesNotThrowAnyException();
	}

	@Test
	void missingActivationFlagIsRejected() {
		MockEnvironment environment = new MockEnvironment()
				.withProperty("spring.datasource.url", MySqlTransactionIntegrationSafetyInitializer.APPROVED_URL)
				.withProperty("spring.datasource.driver-class-name", "com.mysql.cj.jdbc.Driver")
				.withProperty("spring.jpa.hibernate.ddl-auto", "update")
				.withProperty("spring.sql.init.mode", "never");

		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_TRANSACTION_IT=true");
	}

	@Test
	void falseActivationFlagIsRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("MYSQL_TRANSACTION_IT", "false");

		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_TRANSACTION_IT=true");
	}

	@Test
	void simultaneousAuthenticationActivationIsRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("MYSQL_IT", "true");

		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_IT=true");
	}

	@Test
	void simultaneousCategoryActivationIsRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("MYSQL_CATEGORY_IT", "true");

		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_CATEGORY_IT=true");
	}

	@Test
	void allThreeActivationFlagsAreRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("MYSQL_IT", "true");
		environment.setProperty("MYSQL_CATEGORY_IT", "true");

		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_IT=true");
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "   " })
	void missingOrBlankDatasourceUrlIsRejected(String url) {
		MockEnvironment environment = approvedEnvironment("update");
		if (url == null) {
			environment.setProperty("spring.datasource.url", "");
		}
		else {
			environment.setProperty("spring.datasource.url", url);
		}

		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("DB_URL");
	}

	@Test
	void absentDatasourceUrlIsRejected() {
		MockEnvironment environment = new MockEnvironment()
				.withProperty("MYSQL_TRANSACTION_IT", "true")
				.withProperty("spring.datasource.driver-class-name", "com.mysql.cj.jdbc.Driver")
				.withProperty("spring.jpa.hibernate.ddl-auto", "update")
				.withProperty("spring.sql.init.mode", "never");

		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("DB_URL");
	}

	@ParameterizedTest
	@CsvSource({
			"jdbc:mysql://localhost:3307/expense_tracker",
			"jdbc:mysql://localhost:3307/expense_tracker_phase2",
			"jdbc:mysql://localhost:3307/expense_tracker_auth_it",
			"jdbc:mysql://localhost:3307/expense_tracker_auth_manual",
			"jdbc:mysql://localhost:3307/expense_tracker_category_it",
			"jdbc:mysql://localhost:3307/expense_tracker_category_manual",
			"jdbc:mysql://localhost:3307/expense_tracker_transaction_manual",
			"jdbc:mysql://db.example.com:3307/expense_tracker_transaction_it",
			"jdbc:mysql://localhost:3306/expense_tracker_transaction_it"
	})
	void unapprovedDatabaseHostOrPortIsRejected(String url) {
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertApprovedUrl(url))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageNotContaining(url);
	}

	@Test
	void h2UrlOrConflictingDriverIsRejected() {
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertApprovedUrl(
				"jdbc:h2:mem:expense_tracker_transaction_it"))
				.isInstanceOf(IllegalStateException.class);

		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("spring.datasource.driver-class-name", "org.h2.Driver");
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("driver");
	}

	@ParameterizedTest
	@ValueSource(strings = { "create", "create-drop", "drop", "drop-and-create" })
	void destructiveDdlModesAreRejected(String ddl) {
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(approvedEnvironment(ddl)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("ddl-auto");
	}

	@ParameterizedTest
	@ValueSource(strings = { "update", "validate", "none" })
	void safeDdlModesAreAccepted(String ddl) {
		assertThatCode(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(approvedEnvironment(ddl)))
				.doesNotThrowAnyException();
	}

	@ParameterizedTest
	@ValueSource(strings = { "migrate", " ", "unknown" })
	void unknownDdlModesAreRejected(String ddl) {
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(approvedEnvironment(ddl)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("ddl-auto");
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"not-a-jdbc-url",
			"jdbc:mysql://localhost:3307",
			"jdbc:mysql://localhost:3307/expense_tracker_transaction_it/extra",
			"jdbc:mysql://localhost:3307/expense_tracker_transaction_it?serverTimezone=UTC",
			"jdbc:mysql://localhost:3307/expense_tracker_transaction_it#dummy-fragment",
			"jdbc:mysql://localhost:3307/expense_tracker_transaction_it ",
			"jdbc:mariadb://localhost:3307/expense_tracker_transaction_it",
			"jdbc:mysql://root:secret@localhost:3307/expense_tracker_transaction_it"
	})
	void malformedUrlsAndUnapprovedParametersAreRejected(String url) {
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertApprovedUrl(url))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageNotContaining("secret")
				.hasMessageNotContaining("serverTimezone")
				.hasMessageNotContaining("dummy-fragment");
	}

	@Test
	void conflictingSchemaGenerationOrSqlInitializationIsRejected() {
		MockEnvironment schemaAction = approvedEnvironment("update");
		schemaAction.setProperty(
				"spring.jpa.properties.jakarta.persistence.schema-generation.database.action", "drop");
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(schemaAction))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("schema-generation");

		MockEnvironment sqlAlways = approvedEnvironment("update");
		sqlAlways.setProperty("spring.sql.init.mode", "always");
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(sqlAlways))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("SQL initialization");

		MockEnvironment sqlEmbedded = approvedEnvironment("update");
		sqlEmbedded.setProperty("spring.sql.init.mode", "embedded");
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(sqlEmbedded))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("SQL initialization");

		MockEnvironment hbm2ddl = approvedEnvironment("update");
		hbm2ddl.setProperty("spring.jpa.properties.hibernate.hbm2ddl.auto", "create");
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(hbm2ddl))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("hbm2ddl.auto");
	}

	@Test
	void missingDdlAutoIsRejected() {
		MockEnvironment environment = new MockEnvironment()
				.withProperty("MYSQL_TRANSACTION_IT", "true")
				.withProperty("spring.datasource.url", MySqlTransactionIntegrationSafetyInitializer.APPROVED_URL)
				.withProperty("spring.datasource.driver-class-name", "com.mysql.cj.jdbc.Driver")
				.withProperty("spring.sql.init.mode", "never");

		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("ddl-auto");
	}

	@ParameterizedTest
	@CsvSource({
			"spring.datasource.hikari.jdbc-url, jdbc:mysql://localhost:3307/expense_tracker_transaction_manual, hikari.jdbc-url",
			"spring.datasource.hikari.jdbcUrl, jdbc:mysql://localhost:3307/expense_tracker, hikari.jdbc-url",
			"spring.datasource.hikari.data-source-class-name, com.example.AlternateDataSource, data-source-class-name",
			"spring.datasource.type, org.apache.tomcat.jdbc.pool.DataSource, spring.datasource.type",
			"spring.datasource.jndi-name, java:comp/env/jdbc/transaction, jndi-name",
			"spring.datasource.hikari.data-source-jndi, java:comp/env/jdbc/transaction, data-source-jndi",
			"spring.datasource.xa.data-source-class-name, com.example.XaDataSource, xa.data-source-class-name",
			"spring.jpa.properties.hibernate.connection.url, jdbc:mysql://localhost:3307/expense_tracker, hibernate.connection.url",
			"spring.jpa.properties.jakarta.persistence.jdbc.url, jdbc:mysql://localhost:3307/expense_tracker, jakarta.persistence.jdbc.url"
	})
	void alternateDatasourceConfigurationIsRejected(String property, String value, String messageFragment) {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty(property, value);

		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining(messageFragment)
				.hasMessageNotContaining(value);
	}

	@Test
	void nestedDatasourcePropertiesAreRejected() {
		MockEnvironment hikariProperties = approvedEnvironment("update");
		hikariProperties.setProperty("spring.datasource.hikari.data-source-properties.url",
				"jdbc:mysql://localhost:3307/expense_tracker_transaction_manual");
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(hikariProperties))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("data-source-properties")
				.hasMessageNotContaining("expense_tracker_transaction_manual");

		MockEnvironment xaProperties = approvedEnvironment("update");
		xaProperties.setProperty("spring.datasource.xa.properties.URL",
				"jdbc:mysql://localhost:3307/expense_tracker");
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(xaProperties))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("spring.datasource.xa.properties");
	}

	@ParameterizedTest
	@CsvSource({
			"spring.sql.init.schema-locations, classpath:schema.sql",
			"spring.sql.init.data-locations, classpath:data.sql",
			"spring.sql.init.schema-locations[0], classpath:indexed-schema.sql",
			"spring.sql.init.data-locations[0], classpath:indexed-data.sql"
	})
	void sqlScriptLocationsAreRejected(String property, String location) {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty(property, location);

		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("SQL initialization")
				.hasMessageNotContaining(location);
	}

	@Test
	void generateDdlTrueIsRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("spring.jpa.generate-ddl", "true");

		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("generate-ddl=true");
	}

	@Test
	void schemaGenerationScriptsActionCreateIsRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty(
				"spring.jpa.properties.jakarta.persistence.schema-generation.scripts.action", "create");

		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("schema-generation");
	}

	@Test
	void unsafeSchemaAndImportScriptsAreRejected() {
		MockEnvironment createScript = approvedEnvironment("update");
		createScript.setProperty(
				"spring.jpa.properties.jakarta.persistence.schema-generation.create-script-source",
				"classpath:create.sql");
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(createScript))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("create-script-source")
				.hasMessageNotContaining("create.sql");

		MockEnvironment importFiles = approvedEnvironment("update");
		importFiles.setProperty("spring.jpa.properties.hibernate.hbm2ddl.import_files", "classpath:import.sql");
		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(importFiles))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("import_files")
				.hasMessageNotContaining("import.sql");
	}

	@Test
	void exceptionMessagesDoNotDiscloseDummyCredentials() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("spring.datasource.hikari.jdbc-url",
				"jdbc:mysql://dummy-user:dummy-password@localhost:3307/expense_tracker");

		assertThatThrownBy(() -> MySqlTransactionIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageNotContaining("dummy-user")
				.hasMessageNotContaining("dummy-password");
	}

	private static MockEnvironment approvedEnvironment(String ddl) {
		return new MockEnvironment()
				.withProperty("MYSQL_TRANSACTION_IT", "true")
				.withProperty("spring.datasource.url", MySqlTransactionIntegrationSafetyInitializer.APPROVED_URL)
				.withProperty("spring.datasource.driver-class-name", "com.mysql.cj.jdbc.Driver")
				.withProperty("spring.jpa.hibernate.ddl-auto", ddl)
				.withProperty("spring.sql.init.mode", "never");
	}

}
