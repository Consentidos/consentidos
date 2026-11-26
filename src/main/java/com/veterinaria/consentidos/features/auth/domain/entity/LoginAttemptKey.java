package com.veterinaria.consentidos.features.auth.domain.entity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * What a login limit counts. Only two kinds exist, and neither is chosen by the client on each
 * request: the caller's network address (hashed, so addresses are never stored in clear) and
 * the Google account, whose subject Google signs.
 */
public record LoginAttemptKey(String value) {

	private static final String ADDRESS_PREFIX = "address:";
	private static final String ACCOUNT_PREFIX = "account:";

	public LoginAttemptKey {
		if (value == null || !(value.startsWith(ADDRESS_PREFIX) || value.startsWith(ACCOUNT_PREFIX))) {
			throw new IllegalArgumentException("A login attempt key is built with forAddress or forAccount");
		}
	}

	public static LoginAttemptKey forAddress(String clientIp) {
		return new LoginAttemptKey(ADDRESS_PREFIX + sha256Hex(clientIp));
	}

	public static LoginAttemptKey forAccount(String googleSub) {
		return new LoginAttemptKey(ACCOUNT_PREFIX + googleSub);
	}

	private static String sha256Hex(String text) {
		try {
			byte[] hashed = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hashed);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 is required by the JVM", ex);
		}
	}
}
