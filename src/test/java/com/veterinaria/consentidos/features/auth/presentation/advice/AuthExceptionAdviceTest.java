package com.veterinaria.consentidos.features.auth.presentation.advice;

import com.veterinaria.consentidos.features.auth.domain.exception.AuthDependencyUnavailableException;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthCsrfSupport.CsrfValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.context.request.WebRequest;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthExceptionAdviceTest {

	@Mock
	private WebRequest webRequest;

	private AuthExceptionAdvice advice;

	@BeforeEach
	void setUp() {
		advice = new AuthExceptionAdvice();
		when(webRequest.getDescription(false)).thenReturn("uri=/api/auth/login");
	}

	@Test
	void should_returnOpaqueClientMessage_withoutDetail() {
		AuthenticationFailedException ex = AuthenticationFailedException.invalidCredentials(
			"Google account email is not verified"
		);

		ResponseEntity<Map<String, Object>> response = advice.handleAuthenticationFailed(ex, webRequest);

		assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
		Map<String, Object> body = response.getBody();
		assertNotNull(body);
		assertEquals(401, body.get("status"));
		assertEquals("Unauthorized", body.get("error"));
		assertEquals(AuthenticationFailedException.INVALID_CREDENTIALS, body.get("message"));
		assertNotEquals(ex.detail(), body.get("message"));
		assertEquals("/api/auth/login", body.get("path"));
	}

	@Test
	void should_returnAuthenticationRequired_forSessionFailures() {
		AuthenticationFailedException ex = AuthenticationFailedException.authenticationRequired(
			"Refresh token not found"
		);

		ResponseEntity<Map<String, Object>> response = advice.handleAuthenticationFailed(ex, webRequest);

		Map<String, Object> body = response.getBody();
		assertNotNull(body);
		assertEquals(AuthenticationFailedException.AUTHENTICATION_REQUIRED, body.get("message"));
		assertNotEquals("Refresh token not found", body.get("message"));
	}

	@Test
	void should_returnForbidden_forCsrfFailures() {
		ResponseEntity<Map<String, Object>> response = advice.handleCsrfValidation(
			new CsrfValidationException("CSRF validation failed"),
			webRequest
		);

		assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
		Map<String, Object> body = response.getBody();
		assertNotNull(body);
		assertEquals("Forbidden", body.get("error"));
		assertEquals("CSRF validation failed", body.get("message"));
	}

	@Test
	void should_returnServiceUnavailable_withoutInternalDetail() {
		AuthDependencyUnavailableException ex = AuthDependencyUnavailableException.unavailable(
			"Failed to verify Google id_token"
		);

		ResponseEntity<Map<String, Object>> response = advice.handleDependencyUnavailable(ex, webRequest);

		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
		assertEquals(
			String.valueOf(AuthDependencyUnavailableException.DEFAULT_RETRY_AFTER_SECONDS),
			response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)
		);
		Map<String, Object> body = response.getBody();
		assertNotNull(body);
		assertEquals(503, body.get("status"));
		assertEquals("Service Unavailable", body.get("error"));
		assertEquals(AuthDependencyUnavailableException.CLIENT_MESSAGE, body.get("message"));
		assertNotEquals(ex.detail(), body.get("message"));
	}

	@Test
	void should_sanitizePath_againstScriptAndQueryPayloads() {
		when(webRequest.getDescription(false))
			.thenReturn("uri=/api/auth/login<script>alert(1)</script>?x=<img>");

		assertEquals("/api/auth/login", AuthExceptionAdvice.safePath(webRequest));
	}

	@Test
	void should_returnEmptyPath_when_descriptionMissing() {
		when(webRequest.getDescription(false)).thenReturn(null);

		assertEquals("", AuthExceptionAdvice.safePath(webRequest));
	}

	@Test
	void should_returnEmptyPath_when_descriptionBlank() {
		when(webRequest.getDescription(false)).thenReturn("   ");

		assertEquals("", AuthExceptionAdvice.safePath(webRequest));
	}

	@Test
	void should_acceptDescriptionWithoutUriPrefix() {
		when(webRequest.getDescription(false)).thenReturn("/api/auth/refresh");

		assertEquals("/api/auth/refresh", AuthExceptionAdvice.safePath(webRequest));
	}

	@Test
	void should_truncatePath_atMaxSafeLength() {
		when(webRequest.getDescription(false)).thenReturn("uri=/" + "a".repeat(300));

		String path = AuthExceptionAdvice.safePath(webRequest);

		assertEquals(256, path.length());
		assertEquals("/" + "a".repeat(255), path);
	}
}
