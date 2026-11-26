package com.veterinaria.consentidos.features.auth.domain.exception;

import java.time.Duration;

public class LoginTemporarilyBlockedException extends RuntimeException {

	private final Duration retryAfter;

	public LoginTemporarilyBlockedException(Duration retryAfter) {
		super("Login temporarily blocked");
		this.retryAfter = retryAfter;
	}

	/** Whole seconds until the block ends, rounded up and never below one. */
	public long retryAfterSeconds() {
		long seconds = retryAfter.toSeconds() + (retryAfter.toNanosPart() > 0 ? 1 : 0);
		return Math.max(1L, seconds);
	}
}
