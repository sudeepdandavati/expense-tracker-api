package com.expensetracker.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import com.expensetracker.support.JwtTestSupport;

class JwtPropertiesTest {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withUserConfiguration(TestConfig.class)
			.withPropertyValues("spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration");

	@Test
	void validBase64SigningKeyInitializesSuccessfully() {
		contextRunner
				.withPropertyValues(
						"app.jwt.secret=" + JwtTestSupport.base64Secret(32),
						"app.jwt.expiration-ms=3600000")
				.run(context -> assertThat(context).hasSingleBean(JwtProperties.class));
	}

	@Test
	void missingSigningKeyPreventsStartup() {
		contextRunner
				.withPropertyValues("app.jwt.secret=")
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void malformedBase64PreventsStartup() {
		contextRunner
				.withPropertyValues("app.jwt.secret=not-valid-base64!!!")
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void insufficientKeyLengthPreventsStartup() {
		contextRunner
				.withPropertyValues("app.jwt.secret=" + JwtTestSupport.base64Secret(16))
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void zeroExpirationPreventsStartup() {
		contextRunner
				.withPropertyValues(
						"app.jwt.secret=" + JwtTestSupport.base64Secret(32),
						"app.jwt.expiration-ms=0")
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void subSecondExpirationPreventsUsableTokenLifetime() {
		contextRunner
				.withPropertyValues(
						"app.jwt.secret=" + JwtTestSupport.base64Secret(32),
						"app.jwt.expiration-ms=999")
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void negativeExpirationPreventsStartup() {
		contextRunner
				.withPropertyValues(
						"app.jwt.secret=" + JwtTestSupport.base64Secret(32),
						"app.jwt.expiration-ms=-1")
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void manualInitialization_rejectsBlankSecret() {
		JwtProperties properties = new JwtProperties();
		properties.setSecret("   ");
		properties.setExpirationMs(3600000);

		assertThatThrownBy(() -> JwtTestSupport.invokeValidateAndInitialize(properties))
				.isInstanceOf(IllegalStateException.class);
	}

	@Configuration
	@EnableConfigurationProperties(JwtProperties.class)
	static class TestConfig {
	}

}