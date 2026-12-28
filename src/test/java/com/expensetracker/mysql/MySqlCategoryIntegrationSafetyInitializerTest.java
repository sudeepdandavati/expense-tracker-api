package com.expensetracker.mysql;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

class MySqlCategoryIntegrationSafetyInitializerTest {

	@Test
	void p4Safe01_approvedCategoryIntegrationUrlIsAccepted() {
		assertThatCode(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(approvedEnvironment("update")))
				.doesNotThrowAnyException();
	}

	@Test
	void p4Safe02_missingActivationFlagIsRejected() {
		MockEnvironment environment = new MockEnvironment()
				.withProperty("spring.datasource.url", MySqlCategoryIntegrationSafetyInitializer.APPROVED_URL)
				.withProperty("spring.datasource.driver-class-name", "com.mysql.cj.jdbc.Driver")
				.withProperty("spring.jpa.hibernate.ddl-auto", "update")
				.withProperty("spring.sql.init.mode", "never");

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_CATEGORY_IT=true");
	}

	@Test
	void p4Safe03_falseActivationFlagIsRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("MYSQL_CATEGORY_IT", "false");

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_CATEGORY_IT=true");
	}

	@Test
	void p4Safe04_simultaneousAuthenticationActivationIsRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("MYSQL_IT", "true");

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_IT=true");
	}

	@Test
	void p5Safe01_simultaneousTransactionActivationIsRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("MYSQL_TRANSACTION_IT", "true");

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_TRANSACTION_IT=true");
	}

	@Test
	void p5Safe02_allThreeActivationFlagsAreRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("MYSQL_IT", "true");
		environment.setProperty("MYSQL_TRANSACTION_IT", "true");

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_IT=true");
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "   " })
	void p4Safe05_missingOrBlankDatasourceUrlIsRejected(String url) {
		MockEnvironment environment = approvedEnvironment("update");
		if (url == null) {
			environment.setProperty("spring.datasource.url", "");
		}
		else {
			environment.setProperty("spring.datasource.url", url);
		}

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("DB_URL");
	}

	@ParameterizedTest
	@CsvSource({
			"jdbc:mysql://localhost:3307/expense_tracker",
			"jdbc:mysql://localhost:3307/expense_tracker_phase2",
			"jdbc:mysql://localhost:3307/expense_tracker_auth_it",
			"jdbc:mysql://localhost:3307/expense_tracker_auth_manual",
			"jdbc:mysql://localhost:3307/expense_tracker_category_manual",
			"jdbc:mysql://localhost:3307/expense_tracker_transaction_it",
			"jdbc:mysql://localhost:3307/expense_tracker_transaction_manual",
			"jdbc:mysql://db.example.com:3307/expense_tracker_category_it",
			"jdbc:mysql://localhost:3306/expense_tracker_category_it"
	})
	void p4Safe06Through12_unapprovedDatabaseHostOrPortIsRejected(String url) {
		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertApprovedUrl(url))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageNotContaining(url);
	}

	@Test
	void p4Safe13_h2UrlOrConflictingDriverIsRejected() {
		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertApprovedUrl(
				"jdbc:h2:mem:expense_tracker_category_it"))
				.isInstanceOf(IllegalStateException.class);

		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("spring.datasource.driver-class-name", "org.h2.Driver");
		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("driver");
	}

	@ParameterizedTest
	@ValueSource(strings = { "create", "create-drop", "drop", "drop-and-create" })
	void p4Safe14_destructiveDdlModesAreRejected(String ddl) {
		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(approvedEnvironment(ddl)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("ddl-auto");
	}

	@ParameterizedTest
	@ValueSource(strings = { "update", "validate", "none" })
	void p4Safe15_safeDdlModesAreAccepted(String ddl) {
		assertThatCode(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(approvedEnvironment(ddl)))
				.doesNotThrowAnyException();
	}

	@ParameterizedTest
	@ValueSource(strings = { "migrate", " ", "unknown" })
	void p4Safe16_unknownDdlModesAreRejected(String ddl) {
		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(approvedEnvironment(ddl)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("ddl-auto");
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"not-a-jdbc-url",
			"jdbc:mysql://localhost:3307",
			"jdbc:mysql://localhost:3307/expense_tracker_category_it/extra",
			"jdbc:mysql://localhost:3307/expense_tracker_category_it?serverTimezone=UTC",
			"jdbc:mysql://localhost:3307/expense_tracker_category_it ",
			"jdbc:mariadb://localhost:3307/expense_tracker_category_it",
			"jdbc:mysql://root:secret@localhost:3307/expense_tracker_category_it"
	})
	void p4Safe17_malformedUrlsAndUnapprovedParametersAreRejected(String url) {
		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertApprovedUrl(url))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageNotContaining("secret")
				.hasMessageNotContaining("serverTimezone");
	}

	@Test
	void p4Safe18_conflictingSchemaGenerationOrSqlInitializationIsRejected() {
		MockEnvironment schemaAction = approvedEnvironment("update");
		schemaAction.setProperty(
				"spring.jpa.properties.jakarta.persistence.schema-generation.database.action", "drop");
		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(schemaAction))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("schema-generation");

		MockEnvironment sqlInit = approvedEnvironment("update");
		sqlInit.setProperty("spring.sql.init.mode", "always");
		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(sqlInit))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("SQL initialization");

		MockEnvironment sqlEmbedded = approvedEnvironment("update");
		sqlEmbedded.setProperty("spring.sql.init.mode", "embedded");
		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(sqlEmbedded))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("SQL initialization");

		MockEnvironment hbm2ddl = approvedEnvironment("update");
		hbm2ddl.setProperty("spring.jpa.properties.hibernate.hbm2ddl.auto", "create");
		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(hbm2ddl))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("hbm2ddl.auto");
	}

	@ParameterizedTest
	@CsvSource({
			"spring.datasource.hikari.jdbc-url, jdbc:mysql://localhost:3307/expense_tracker_category_manual, hikari.jdbc-url",
			"spring.datasource.hikari.jdbcUrl, jdbc:mysql://localhost:3307/expense_tracker, hikari.jdbc-url",
			"spring.datasource.hikari.data-source-class-name, com.example.AlternateDataSource, data-source-class-name",
			"spring.datasource.type, org.apache.tomcat.jdbc.pool.DataSource, spring.datasource.type",
			"spring.datasource.jndi-name, java:comp/env/jdbc/category, jndi-name",
			"spring.datasource.hikari.data-source-jndi, java:comp/env/jdbc/category, data-source-jndi",
			"spring.jpa.properties.hibernate.connection.url, jdbc:mysql://localhost:3307/expense_tracker, hibernate.connection.url",
			"spring.jpa.properties.jakarta.persistence.jdbc.url, jdbc:mysql://localhost:3307/expense_tracker, jakarta.persistence.jdbc.url"
	})
	void p4Safe19Through24_alternateDatasourceConfigurationIsRejected(String property, String value,
			String messageFragment) {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty(property, value);

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining(messageFragment)
				.hasMessageNotContaining(value);
	}

	@Test
	void p4Safe25_nestedDatasourcePropertiesAreRejected() {
		MockEnvironment hikariProperties = approvedEnvironment("update");
		hikariProperties.setProperty("spring.datasource.hikari.data-source-properties.url",
				"jdbc:mysql://localhost:3307/expense_tracker_category_manual");
		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(hikariProperties))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("data-source-properties")
				.hasMessageNotContaining("expense_tracker_category_manual");

		MockEnvironment xaProperties = approvedEnvironment("update");
		xaProperties.setProperty("spring.datasource.xa.properties.URL",
				"jdbc:mysql://localhost:3307/expense_tracker");
		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(xaProperties))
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
	void p4Safe26Through29_sqlScriptLocationsAreRejected(String property, String location) {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty(property, location);

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("SQL initialization")
				.hasMessageNotContaining(location);
	}

	@Test
	void p4Safe30_generateDdlTrueIsRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("spring.jpa.generate-ddl", "true");

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("generate-ddl=true");
	}

	@Test
	void p4Safe31_schemaGenerationScriptsActionCreateIsRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty(
				"spring.jpa.properties.jakarta.persistence.schema-generation.scripts.action", "create");

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("schema-generation");
	}

	@Test
	void p4Safe32_absentDatasourceUrlIsRejected() {
		MockEnvironment environment = new MockEnvironment()
				.withProperty("MYSQL_CATEGORY_IT", "true")
				.withProperty("spring.datasource.driver-class-name", "com.mysql.cj.jdbc.Driver")
				.withProperty("spring.jpa.hibernate.ddl-auto", "update")
				.withProperty("spring.sql.init.mode", "never");

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("DB_URL");
	}

	@Test
	void p4Safe33_jdbcUrlFragmentIsRejected() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("spring.datasource.url",
				"jdbc:mysql://localhost:3307/expense_tracker_category_it#dummy-fragment");

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("URL parameters")
				.hasMessageNotContaining("dummy-fragment");
	}

	@Test
	void p4Safe34_missingDdlAutoIsRejected() {
		MockEnvironment environment = new MockEnvironment()
				.withProperty("MYSQL_CATEGORY_IT", "true")
				.withProperty("spring.datasource.url", MySqlCategoryIntegrationSafetyInitializer.APPROVED_URL)
				.withProperty("spring.datasource.driver-class-name", "com.mysql.cj.jdbc.Driver")
				.withProperty("spring.sql.init.mode", "never");

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("ddl-auto");
	}

	@Test
	void p4Safe35_exceptionMessagesDoNotDiscloseDummyCredentials() {
		MockEnvironment environment = approvedEnvironment("update");
		environment.setProperty("spring.datasource.hikari.jdbc-url",
				"jdbc:mysql://dummy-user:dummy-password@localhost:3307/expense_tracker");

		assertThatThrownBy(() -> MySqlCategoryIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageNotContaining("dummy-user")
				.hasMessageNotContaining("dummy-password");
	}

	private static MockEnvironment approvedEnvironment(String ddl) {
		return new MockEnvironment()
				.withProperty("MYSQL_CATEGORY_IT", "true")
				.withProperty("spring.datasource.url", MySqlCategoryIntegrationSafetyInitializer.APPROVED_URL)
				.withProperty("spring.datasource.driver-class-name", "com.mysql.cj.jdbc.Driver")
				.withProperty("spring.jpa.hibernate.ddl-auto", ddl)
				.withProperty("spring.sql.init.mode", "never");
	}

}
