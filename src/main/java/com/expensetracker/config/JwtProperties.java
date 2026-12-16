package com.expensetracker.config;

import javax.crypto.SecretKey;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

@Validated
@ConfigurationProperties(prefix = "app.jwt")
public class JwtProperties {

	private static final int MIN_KEY_BYTES = 32;

	@NotBlank
	private String secret;

	@Positive
	private long expirationMs = 3_600_000L;

	private SecretKey signingKey;

	@PostConstruct
	void validateAndInitialize() {
		if (secret.isBlank()) {
			throw new IllegalStateException("JWT secret must be configured (set JWT_SECRET environment variable)");
		}
		byte[] keyBytes;
		try {
			keyBytes = Decoders.BASE64.decode(secret.trim());
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalStateException("JWT secret must be valid Base64", ex);
		}
		if (keyBytes.length < MIN_KEY_BYTES) {
			throw new IllegalStateException(
					"JWT secret must decode to at least 256 bits (" + MIN_KEY_BYTES + " bytes)");
		}
		if (expirationMs < 1_000L) {
			throw new IllegalStateException(
					"JWT expiration must be at least 1000 milliseconds so the token lifetime is at least one second");
		}
		this.signingKey = Keys.hmacShaKeyFor(keyBytes);
	}

	public String getSecret() {
		return secret;
	}

	public void setSecret(String secret) {
		this.secret = secret;
	}

	public long getExpirationMs() {
		return expirationMs;
	}

	public void setExpirationMs(long expirationMs) {
		this.expirationMs = expirationMs;
	}

	public SecretKey getSigningKey() {
		return signingKey;
	}

	public long getExpirationSeconds() {
		return expirationMs / 1000;
	}

}