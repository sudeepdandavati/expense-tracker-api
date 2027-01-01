package com.expensetracker.security;

import java.time.Clock;
import java.time.Instant;
import java.util.Date;

import org.springframework.stereotype.Service;

import com.expensetracker.config.JwtProperties;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.SignatureException;

@Service
public class JwtService {

	private final JwtProperties jwtProperties;
	private final Clock clock;

	public JwtService(JwtProperties jwtProperties, Clock clock) {
		this.jwtProperties = jwtProperties;
		this.clock = clock;
	}

	public String generateToken(String normalizedEmail) {
		requireValidSubject(normalizedEmail);
		Instant issuedAt = clock.instant();
		long lifetimeSeconds = jwtProperties.getExpirationSeconds();
		if (lifetimeSeconds <= 0) {
			throw new IllegalStateException("JWT expiration must be positive");
		}
		Instant expiresAt = issuedAt.plusSeconds(lifetimeSeconds);
		return Jwts.builder()
				.subject(normalizedEmail)
				.issuedAt(Date.from(issuedAt))
				.expiration(Date.from(expiresAt))
				.signWith(jwtProperties.getSigningKey(), Jwts.SIG.HS256)
				.compact();
	}

	public String validateTokenAndExtractSubject(String token) {
		Claims claims = parseAndValidateClaims(token);
		String subject = claims.getSubject();
		requireValidSubject(subject);
		return subject;
	}

	public void validateTokenForUser(String token, String normalizedEmail) {
		String subject = validateTokenAndExtractSubject(token);
		if (!subject.equals(normalizedEmail)) {
			throw new InvalidTokenException("Token subject does not match authenticated user");
		}
	}

	io.jsonwebtoken.JwtParserBuilder restrictedParserBuilder() {
		return Jwts.parser()
				.verifyWith(jwtProperties.getSigningKey())
				.zip().clear().and()
				.clock(() -> Date.from(clock.instant()))
				.sig()
				.remove(Jwts.SIG.NONE)
				.remove(Jwts.SIG.HS384)
				.remove(Jwts.SIG.HS512)
				.remove(Jwts.SIG.RS256)
				.remove(Jwts.SIG.RS384)
				.remove(Jwts.SIG.RS512)
				.remove(Jwts.SIG.PS256)
				.remove(Jwts.SIG.PS384)
				.remove(Jwts.SIG.PS512)
				.remove(Jwts.SIG.ES256)
				.remove(Jwts.SIG.ES384)
				.remove(Jwts.SIG.ES512)
				.remove(Jwts.SIG.EdDSA)
				.and();
	}

	private Claims parseAndValidateClaims(String token) {
		if (token == null || token.isBlank()) {
			throw new InvalidTokenException("Token is missing");
		}
		try {
			var parsedClaims = restrictedParserBuilder().build().parseSignedClaims(token);
			String algorithm = parsedClaims.getHeader().getAlgorithm();
			if (!Jwts.SIG.HS256.getId().equals(algorithm)) {
				throw new InvalidTokenException("Unsupported token signing algorithm");
			}
			Claims claims = parsedClaims.getPayload();
			if (claims.getExpiration() == null) {
				throw new InvalidTokenException("Token is missing expiration");
			}
			return claims;
		}
		catch (ExpiredJwtException exception) {
			throw new InvalidTokenException("Token is expired", exception);
		}
		catch (SignatureException exception) {
			throw new InvalidTokenException("Token signature is invalid", exception);
		}
		catch (JwtException exception) {
			if (isUnsupportedAlgorithm(exception)) {
				throw new InvalidTokenException("Unsupported token signing algorithm", exception);
			}
			throw new InvalidTokenException("Token is invalid", exception);
		}
	}

	private static boolean isUnsupportedAlgorithm(Throwable exception) {
		Throwable current = exception;
		while (current != null) {
			String message = current.getMessage();
			if (message != null && message.toLowerCase(java.util.Locale.ROOT).contains("algorithm")) {
				return true;
			}
			current = current.getCause();
		}
		return false;
	}

	private static void requireValidSubject(String subject) {
		if (subject == null || subject.isBlank()) {
			throw new InvalidTokenException("Token subject is missing");
		}
	}

}