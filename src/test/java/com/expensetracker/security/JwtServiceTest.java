package com.expensetracker.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.expensetracker.config.JwtProperties;
import com.expensetracker.support.JwtTestSupport;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.UnsupportedJwtException;

class JwtServiceTest {

	private static final String EMAIL = "user@example.com";

	private static final Instant FIXED_INSTANT = Instant.parse("2026-01-01T12:00:00Z");

	private JwtProperties jwtProperties;

	private Clock clock;

	private JwtService jwtService;

	@BeforeEach
	void setUp() {
		jwtProperties = JwtTestSupport.defaultTestProperties();
		clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
		jwtService = new JwtService(jwtProperties, clock);
	}

	@Test
	void generateToken_includesSubjectIssuedAtAndExpirationClaims() {
		String token = jwtService.generateToken(EMAIL);

		var parsed = Jwts.parser()
				.verifyWith(jwtProperties.getSigningKey())
				.clock(() -> Date.from(FIXED_INSTANT))
				.build()
				.parseSignedClaims(token);

		assertThat(parsed.getHeader().getAlgorithm()).isEqualTo(Jwts.SIG.HS256.getId());
		assertThat(parsed.getPayload().getSubject()).isEqualTo(EMAIL);
		assertThat(parsed.getPayload().getIssuedAt()).isEqualTo(Date.from(FIXED_INSTANT));
		assertThat(parsed.getPayload().getExpiration())
				.isEqualTo(Date.from(FIXED_INSTANT.plusSeconds(jwtProperties.getExpirationSeconds())));
	}

	@Test
	void validateTokenAndExtractSubject_acceptsValidToken() {
		String token = jwtService.generateToken(EMAIL);

		assertThat(jwtService.validateTokenAndExtractSubject(token)).isEqualTo(EMAIL);
	}

	@Test
	void validateToken_rejectsCompressedSignedClaimsEvenWithValidSignature() {
		String token = Jwts.builder()
				.subject(EMAIL)
				.expiration(Date.from(FIXED_INSTANT.plusSeconds(60)))
				.compressWith(Jwts.ZIP.GZIP)
				.signWith(jwtProperties.getSigningKey(), Jwts.SIG.HS256)
				.compact();

		assertThatThrownBy(() -> jwtService.validateTokenAndExtractSubject(token))
				.isInstanceOf(InvalidTokenException.class)
				.hasCauseInstanceOf(UnsupportedJwtException.class);
	}

	@Test
	void restrictedParser_rejectsCompressedJweEvenWithCorrectDecryptionKey() {
		var key = Jwts.ENC.A256GCM.key().build();
		String token = Jwts.builder()
				.subject(EMAIL)
				.compressWith(Jwts.ZIP.DEF)
				.encryptWith(key, Jwts.ENC.A256GCM)
				.compact();

		assertThatThrownBy(() -> jwtService.validateTokenAndExtractSubject(token))
				.isInstanceOf(InvalidTokenException.class);

		// Isolate decompression rejection from the production parser's lack of a decryption key.
		var parser = jwtService.restrictedParserBuilder().decryptWith(key).build();
		assertThatThrownBy(() -> parser.parseEncryptedClaims(token))
				.isInstanceOf(UnsupportedJwtException.class);
	}

	@Test
	void validateTokenForUser_rejectsMismatchedIdentity() {
		String token = jwtService.generateToken(EMAIL);

		assertThatThrownBy(() -> jwtService.validateTokenForUser(token, "other@example.com"))
				.isInstanceOf(InvalidTokenException.class);
	}

	@Test
	void validateToken_rejectsExpiredTokenUsingDeterministicClock() {
		jwtProperties = JwtTestSupport.initializedProperties(
				JwtTestSupport.base64Secret(32), 1_000L);
		clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
		jwtService = new JwtService(jwtProperties, clock);

		String token = jwtService.generateToken(EMAIL);
		Clock expiredClock = Clock.offset(clock, Duration.ofSeconds(2));
		JwtService expiredJwtService = new JwtService(jwtProperties, expiredClock);

		assertThatThrownBy(() -> expiredJwtService.validateTokenAndExtractSubject(token))
				.isInstanceOf(InvalidTokenException.class)
				.hasMessageContaining("expired");
	}

	@Test
	void validateToken_rejectsTamperedToken() {
		String token = jwtService.generateToken(EMAIL);
		String tampered = token.substring(0, token.length() - 2) + "xx";

		assertThatThrownBy(() -> jwtService.validateTokenAndExtractSubject(tampered))
				.isInstanceOf(InvalidTokenException.class);
	}

	@Test
	void validateToken_rejectsMalformedToken() {
		assertThatThrownBy(() -> jwtService.validateTokenAndExtractSubject("not-a-jwt"))
				.isInstanceOf(InvalidTokenException.class);
	}

	@Test
	void validateToken_rejectsTokenSignedWithWrongSecret() {
		JwtProperties otherProperties = JwtTestSupport.initializedProperties(
				JwtTestSupport.base64Secret(33), 3_600_000L);
		JwtService otherJwtService = new JwtService(otherProperties, clock);
		String token = otherJwtService.generateToken(EMAIL);

		assertThatThrownBy(() -> jwtService.validateTokenAndExtractSubject(token))
				.isInstanceOf(InvalidTokenException.class);
	}

	@Test
	void validateToken_rejectsUnsupportedSigningAlgorithm() {
		JwtProperties hs384KeyProperties = JwtTestSupport.initializedProperties(
				JwtTestSupport.base64Secret(48), 3_600_000L);
		JwtService validatingService = new JwtService(hs384KeyProperties, clock);
		String token = Jwts.builder()
				.subject(EMAIL)
				.issuedAt(Date.from(FIXED_INSTANT))
				.expiration(Date.from(FIXED_INSTANT.plusSeconds(60)))
				.signWith(hs384KeyProperties.getSigningKey(), Jwts.SIG.HS384)
				.compact();

		assertThatThrownBy(() -> validatingService.validateTokenAndExtractSubject(token))
				.isInstanceOf(InvalidTokenException.class);
	}

	@Test
	void validateToken_rejectsMissingExpirationClaim() {
		String token = Jwts.builder()
				.subject(EMAIL)
				.issuedAt(Date.from(FIXED_INSTANT))
				.signWith(jwtProperties.getSigningKey(), Jwts.SIG.HS256)
				.compact();

		assertThatThrownBy(() -> jwtService.validateTokenAndExtractSubject(token))
				.isInstanceOf(InvalidTokenException.class)
				.hasMessageContaining("expiration");
	}

	@Test
	void generateToken_rejectsBlankSubject() {
		assertThatThrownBy(() -> jwtService.generateToken("   "))
				.isInstanceOf(InvalidTokenException.class);
	}

	@Test
	void validateToken_rejectsMissingSubjectClaim() {
		String token = Jwts.builder()
				.issuedAt(Date.from(FIXED_INSTANT))
				.expiration(Date.from(FIXED_INSTANT.plusSeconds(60)))
				.signWith(jwtProperties.getSigningKey(), Jwts.SIG.HS256)
				.compact();

		assertThatThrownBy(() -> jwtService.validateTokenAndExtractSubject(token))
				.isInstanceOf(InvalidTokenException.class)
				.hasMessageContaining("subject");
	}

	@Test
	void signingKey_longerThan256BitsIsSupported() {
		JwtProperties longKeyProperties = JwtTestSupport.initializedProperties(
				JwtTestSupport.base64Secret(48), 3_600_000L);
		JwtService service = new JwtService(longKeyProperties, clock);

		String token = service.generateToken(EMAIL);

		assertThat(service.validateTokenAndExtractSubject(token)).isEqualTo(EMAIL);
	}

}