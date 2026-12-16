package com.expensetracker.support;

import java.lang.reflect.Method;
import java.util.Base64;

import com.expensetracker.config.JwtProperties;

public final class JwtTestSupport {

	private JwtTestSupport() {
	}

	public static JwtProperties initializedProperties(String secretBase64, long expirationMs) {
		JwtProperties properties = new JwtProperties();
		properties.setSecret(secretBase64);
		properties.setExpirationMs(expirationMs);
		invokeValidateAndInitialize(properties);
		return properties;
	}

	public static JwtProperties defaultTestProperties() {
		return initializedProperties("YmFzZTY0LXRlc3Qtc2VjcmV0LWtleS1waGFzZS0zLWF1dGg=", 3_600_000L);
	}

	public static String base64Secret(int numBytes) {
		byte[] bytes = new byte[numBytes];
		for (int i = 0; i < numBytes; i++) {
			bytes[i] = (byte) i;
		}
		return Base64.getEncoder().encodeToString(bytes);
	}

	public static void invokeValidateAndInitialize(JwtProperties properties) {
		try {
			Method method = JwtProperties.class.getDeclaredMethod("validateAndInitialize");
			method.setAccessible(true);
			method.invoke(properties);
		}
		catch (ReflectiveOperationException exception) {
			throw new IllegalStateException(exception);
		}
	}

}