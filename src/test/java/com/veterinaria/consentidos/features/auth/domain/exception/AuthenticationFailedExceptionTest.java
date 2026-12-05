package com.veterinaria.consentidos.features.auth.domain.exception;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class AuthenticationFailedExceptionTest {

	@Test
	void should_exposeOpaqueInvalidCredentialsMessage() {
		AuthenticationFailedException ex = AuthenticationFailedException.invalidCredentials("Invalid Google id_token");

		assertEquals(AuthenticationFailedException.INVALID_CREDENTIALS, ex.getMessage());
		assertEquals(AuthenticationFailedException.INVALID_CREDENTIALS, ex.clientMessage());
		assertEquals("Invalid Google id_token", ex.detail());
		assertNull(ex.getCause());
	}

	@Test
	void should_defaultDetail_when_invalidCredentialsHasNoDetail() {
		AuthenticationFailedException ex = AuthenticationFailedException.invalidCredentials();

		assertEquals(AuthenticationFailedException.INVALID_CREDENTIALS, ex.getMessage());
		assertEquals(AuthenticationFailedException.INVALID_CREDENTIALS, ex.detail());
	}

	@Test
	void should_fallbackDetail_when_blankDetailProvided() {
		AuthenticationFailedException ex = AuthenticationFailedException.invalidCredentials("   ");

		assertEquals(AuthenticationFailedException.INVALID_CREDENTIALS, ex.getMessage());
		assertEquals(AuthenticationFailedException.INVALID_CREDENTIALS, ex.detail());
	}

	@Test
	void should_keepCause_when_provided() {
		IllegalArgumentException cause = new IllegalArgumentException("bad jwt");
		AuthenticationFailedException ex = AuthenticationFailedException.invalidCredentials("Invalid Google id_token", cause);

		assertEquals(AuthenticationFailedException.INVALID_CREDENTIALS, ex.getMessage());
		assertEquals("Invalid Google id_token", ex.detail());
		assertSame(cause, ex.getCause());
	}

	@Test
	void should_exposeOpaqueAuthenticationRequiredMessage() {
		AuthenticationFailedException ex = AuthenticationFailedException.authenticationRequired("User is not active");

		assertEquals(AuthenticationFailedException.AUTHENTICATION_REQUIRED, ex.getMessage());
		assertEquals(AuthenticationFailedException.AUTHENTICATION_REQUIRED, ex.clientMessage());
		assertEquals("User is not active", ex.detail());
	}

	@Test
	void should_defaultDetail_when_authenticationRequiredHasNoDetail() {
		AuthenticationFailedException ex = AuthenticationFailedException.authenticationRequired();

		assertEquals(AuthenticationFailedException.AUTHENTICATION_REQUIRED, ex.getMessage());
		assertEquals(AuthenticationFailedException.AUTHENTICATION_REQUIRED, ex.detail());
	}
}
