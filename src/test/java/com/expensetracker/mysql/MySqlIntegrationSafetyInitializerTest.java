package com.expensetracker.mysql;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class MySqlIntegrationSafetyInitializerTest {

	@Test
	void rejectsMissingFlagBlankUrlAndOtherDatabases() {
		MockEnvironment environment = new MockEnvironment();
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MYSQL_IT=true");

		environment.setProperty("MYSQL_IT", "true");
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("DB_URL");

		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertApprovedUrl(
				"jdbc:h2:mem:expense_tracker_auth_it"))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertApprovedUrl(
				"jdbc:mysql://localhost:3307/expense_tracker"))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertApprovedUrl(
				"jdbc:mysql://localhost:3307/expense_tracker_phase2"))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void acceptsOnlyTheApprovedDatabaseAndRejectsDestructiveDdl() {
		MockEnvironment environment = new MockEnvironment()
				.withProperty("MYSQL_IT", "true")
				.withProperty("spring.datasource.url",
						MySqlIntegrationSafetyInitializer.APPROVED_URL + "?serverTimezone=UTC")
				.withProperty("spring.jpa.hibernate.ddl-auto", "create-drop");

		MySqlIntegrationSafetyInitializer.assertApprovedUrl(
				MySqlIntegrationSafetyInitializer.APPROVED_URL + "?serverTimezone=UTC");
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertApprovedUrl(
				"jdbc:mysql://localhost:3306/expense_tracker_auth_it"))
				.isInstanceOf(IllegalStateException.class);

		environment.setProperty("spring.datasource.url", MySqlIntegrationSafetyInitializer.APPROVED_URL);
		assertThatThrownBy(() -> MySqlIntegrationSafetyInitializer.assertSafe(environment))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("ddl-auto");
	}

}
