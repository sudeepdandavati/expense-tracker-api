package com.expensetracker.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.expensetracker.support.JwtTestSupport;

import io.jsonwebtoken.lang.Registry;

class JwtParserAlgorithmRegistryTest {

	@Test
	void restrictedParserAllowsOnlyHs256() throws Exception {
		JwtService jwtService = new JwtService(
				JwtTestSupport.defaultTestProperties(),
				Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));
		Object builder = jwtService.restrictedParserBuilder();
		Field signatureAlgorithms = builder.getClass().getDeclaredField("sigAlgs");
		signatureAlgorithms.setAccessible(true);
		@SuppressWarnings("unchecked")
		Registry<String, ?> registry = (Registry<String, ?>) signatureAlgorithms.get(builder);

		assertThat(registry.keySet()).containsExactly(io.jsonwebtoken.Jwts.SIG.HS256.getId());
		assertThat(Set.copyOf(registry.keySet())).containsExactly("HS256");
	}

}
