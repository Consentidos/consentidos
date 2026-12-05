package com.veterinaria.consentidos.features.auth.domain.exception;

/**
 * Auth dependency outage (Google certs, Redis, etc.) mapped to HTTP 503.
 * {@link #detail()} is for server logs only and must not be returned to browsers.
 */
public final class AuthDependencyUnavailableException extends RuntimeException {

	public static final String CLIENT_MESSAGE = "Authentication service temporarily unavailable";
	public static final long DEFAULT_RETRY_AFTER_SECONDS = 30L;

	private final String detail;

	private AuthDependencyUnavailableException(String detail, Throwable cause) {
		super(CLIENT_MESSAGE, cause);
		this.detail = detail == null || detail.isBlank() ? CLIENT_MESSAGE : detail;
	}

	public String detail() {
		return detail;
	}

	public long retryAfterSeconds() {
		return DEFAULT_RETRY_AFTER_SECONDS;
	}

	public static AuthDependencyUnavailableException unavailable(String detail) {
		return new AuthDependencyUnavailableException(detail, null);
	}

	public static AuthDependencyUnavailableException unavailable(String detail, Throwable cause) {
		return new AuthDependencyUnavailableException(detail, cause);
	}
}
