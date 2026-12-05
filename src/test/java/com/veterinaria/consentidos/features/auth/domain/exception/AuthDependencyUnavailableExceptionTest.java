package com.veterinaria.consentidos.features.auth.domain.exception;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class AuthDependencyUnavailableExceptionTest {

	@Test
	void should_exposeOpaqueClientMessageAndDetail() {
		AuthDependencyUnavailableException ex = AuthDependencyUnavailableException.unavailable(
			"Failed to verify Google id_token"
		);

		assertEquals(AuthDependencyUnavailableException.CLIENT_MESSAGE, ex.getMessage());
		assertEquals("Failed to verify Google id_token", ex.detail());
		assertEquals(AuthDependencyUnavailableException.DEFAULT_RETRY_AFTER_SECONDS, ex.retryAfterSeconds());
		assertNull(ex.getCause());
	}

	@Test
	void should_fallbackDetail_when_blank() {
		AuthDependencyUnavailableException ex = AuthDependencyUnavailableException.unavailable("   ");

		assertEquals(AuthDependencyUnavailableException.CLIENT_MESSAGE, ex.detail());
	}

	@Test
	void should_fallbackDetail_when_null() {
		AuthDependencyUnavailableException ex = AuthDependencyUnavailableException.unavailable(null);

		assertEquals(AuthDependencyUnavailableException.CLIENT_MESSAGE, ex.detail());
	}

	@Test
	void should_keepCause() {
		IllegalStateException cause = new IllegalStateException("certs");
		AuthDependencyUnavailableException ex = AuthDependencyUnavailableException.unavailable(
			"Failed to verify Google id_token",
			cause
		);

		assertSame(cause, ex.getCause());
		assertEquals("Failed to verify Google id_token", ex.detail());
	}
}
