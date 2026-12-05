package com.veterinaria.consentidos.features.auth.domain.exception;

/**
 * Authentication failure that maps to HTTP 401 with a stable client message.
 * {@link #detail()} is for server logs only and must not be returned to browsers.
 */
public final class AuthenticationFailedException extends RuntimeException {

	public static final String INVALID_CREDENTIALS = "Invalid login credentials";
	public static final String AUTHENTICATION_REQUIRED = "Authentication required";

	private final Kind kind;
	private final String detail;

	private AuthenticationFailedException(Kind kind, String detail, Throwable cause) {
		super(kind.clientMessage(), cause);
		this.kind = kind;
		this.detail = detail == null || detail.isBlank() ? kind.clientMessage() : detail;
	}

	public String detail() {
		return detail;
	}

	/** Stable browser-facing message; never derived from request or provider text. */
	public String clientMessage() {
		return kind.clientMessage();
	}

	public static AuthenticationFailedException invalidCredentials() {
		return new AuthenticationFailedException(Kind.INVALID_CREDENTIALS, null, null);
	}

	public static AuthenticationFailedException invalidCredentials(String detail) {
		return new AuthenticationFailedException(Kind.INVALID_CREDENTIALS, detail, null);
	}

	public static AuthenticationFailedException invalidCredentials(String detail, Throwable cause) {
		return new AuthenticationFailedException(Kind.INVALID_CREDENTIALS, detail, cause);
	}

	public static AuthenticationFailedException authenticationRequired() {
		return new AuthenticationFailedException(Kind.AUTHENTICATION_REQUIRED, null, null);
	}

	public static AuthenticationFailedException authenticationRequired(String detail) {
		return new AuthenticationFailedException(Kind.AUTHENTICATION_REQUIRED, detail, null);
	}

	private enum Kind {
		INVALID_CREDENTIALS(AuthenticationFailedException.INVALID_CREDENTIALS),
		AUTHENTICATION_REQUIRED(AuthenticationFailedException.AUTHENTICATION_REQUIRED);

		private final String clientMessage;

		Kind(String clientMessage) {
			this.clientMessage = clientMessage;
		}

		String clientMessage() {
			return clientMessage;
		}
	}
}
