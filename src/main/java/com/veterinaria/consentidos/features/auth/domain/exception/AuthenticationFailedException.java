package com.veterinaria.consentidos.features.auth.domain.exception;

/**
 * Authentication failure that maps to HTTP 401 with a stable client message.
 * {@link #detail()} is for server logs only and must not be returned to browsers.
 */
public final class AuthenticationFailedException extends RuntimeException {

	public static final String INVALID_CREDENTIALS = "Invalid login credentials";
	public static final String AUTHENTICATION_REQUIRED = "Authentication required";

	private final String detail;

	private AuthenticationFailedException(String clientMessage, String detail, Throwable cause) {
		super(clientMessage, cause);
		this.detail = detail == null || detail.isBlank() ? clientMessage : detail;
	}

	public String detail() {
		return detail;
	}

	public static AuthenticationFailedException invalidCredentials() {
		return new AuthenticationFailedException(INVALID_CREDENTIALS, null, null);
	}

	public static AuthenticationFailedException invalidCredentials(String detail) {
		return new AuthenticationFailedException(INVALID_CREDENTIALS, detail, null);
	}

	public static AuthenticationFailedException invalidCredentials(String detail, Throwable cause) {
		return new AuthenticationFailedException(INVALID_CREDENTIALS, detail, cause);
	}

	public static AuthenticationFailedException authenticationRequired() {
		return new AuthenticationFailedException(AUTHENTICATION_REQUIRED, null, null);
	}

	public static AuthenticationFailedException authenticationRequired(String detail) {
		return new AuthenticationFailedException(AUTHENTICATION_REQUIRED, detail, null);
	}
}
