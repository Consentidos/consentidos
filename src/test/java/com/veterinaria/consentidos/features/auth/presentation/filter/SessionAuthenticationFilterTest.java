package com.veterinaria.consentidos.features.auth.presentation.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.veterinaria.consentidos.features.auth.application.usecase.GetAuthSessionUseCase;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthDependencyUnavailableException;
import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthCsrfProperties;
import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthSessionCookieProperties;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthCsrfSupport;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthSessionCookieSupport;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SessionAuthenticationFilterTest {

	@Mock
	private GetAuthSessionUseCase getAuthSessionUseCase = mock(GetAuthSessionUseCase.class);

	private SessionAuthenticationFilter filter;

	@BeforeEach
	void setUp() {
		AuthSessionCookieSupport cookies = new AuthSessionCookieSupport(
			new AuthSessionCookieProperties("consentidos_session", false)
		);
		AuthCsrfSupport csrf = new AuthCsrfSupport(new AuthCsrfProperties("X-Token-CSRF", "1"));
		filter = new SessionAuthenticationFilter(getAuthSessionUseCase, cookies, csrf, new ObjectMapper());
	}

	@Test
	void shouldRejectProtectedGetWithoutCookie() throws ServletException, IOException {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/persons");
		MockHttpServletResponse response = new MockHttpServletResponse();

		filter.doFilter(request, response, new MockFilterChain());

		assertEquals(401, response.getStatus());
	}

	@Test
	void shouldRejectSessionProbeWithoutCookie() throws ServletException, IOException {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/session");
		MockHttpServletResponse response = new MockHttpServletResponse();

		filter.doFilter(request, response, new MockFilterChain());

		assertEquals(401, response.getStatus());
	}

	@Test
	void shouldRejectMutatingRequestWithoutCsrf() throws ServletException, IOException {
		when(getAuthSessionUseCase.execute("session-1")).thenReturn(Optional.of(
			new RefreshTokenSession("t1", "u1", "session-1", Instant.now().plusSeconds(60), Instant.now(), null, null)
		));

		MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/persons");
		request.setCookies(new jakarta.servlet.http.Cookie("consentidos_session", "session-1"));
		MockHttpServletResponse response = new MockHttpServletResponse();

		filter.doFilter(request, response, new MockFilterChain());

		assertEquals(403, response.getStatus());
	}

	@Test
	void shouldPassAuthenticatedGetAndAttachSession() throws ServletException, IOException {
		RefreshTokenSession session = new RefreshTokenSession(
			"t1", "u1", "session-1", Instant.now().plusSeconds(60), Instant.now(), null, null
		);
		when(getAuthSessionUseCase.execute("session-1")).thenReturn(Optional.of(session));

		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/persons");
		request.setCookies(new jakarta.servlet.http.Cookie("consentidos_session", "session-1"));
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		filter.doFilter(request, response, chain);

		assertEquals(200, response.getStatus());
		assertNotNull(request.getAttribute(SessionAuthenticationFilter.SESSION_ATTRIBUTE));
	}

	@Test
	void should_skipOptionsAndAuthControllerMutations() {
		assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("OPTIONS", "/api/persons")));
		assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/auth/login")));
		assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/auth/refresh")));
		assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/auth/logout")));
		assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("GET", "/api/health")));
	}

	@Test
	void should_rejectWithoutChangingCookie_when_sessionUnknown() throws ServletException, IOException {
		when(getAuthSessionUseCase.execute("gone")).thenReturn(Optional.empty());

		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/persons");
		request.setCookies(new jakarta.servlet.http.Cookie("consentidos_session", "gone"));
		MockHttpServletResponse response = new MockHttpServletResponse();

		MockFilterChain chain = new MockFilterChain();
		filter.doFilter(request, response, chain);

		assertEquals(401, response.getStatus());
		assertNull(response.getHeader("Set-Cookie"));
		assertNull(request.getAttribute(SessionAuthenticationFilter.SESSION_ATTRIBUTE));
		assertNull(chain.getRequest());
	}

	@Test
	void should_passAuthenticatedMutation_when_csrfPresent() throws ServletException, IOException {
		when(getAuthSessionUseCase.execute("session-1")).thenReturn(Optional.of(
			new RefreshTokenSession("t1", "u1", "session-1", Instant.now().plusSeconds(60), Instant.now(), null, null)
		));

		MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/api/persons/1");
		request.setCookies(new jakarta.servlet.http.Cookie("consentidos_session", "session-1"));
		request.addHeader("X-Token-CSRF", "1");
		MockHttpServletResponse response = new MockHttpServletResponse();

		filter.doFilter(request, response, new MockFilterChain());

		assertEquals(200, response.getStatus());
		assertNotNull(request.getAttribute(SessionAuthenticationFilter.SESSION_ATTRIBUTE));
		verify(getAuthSessionUseCase).execute("session-1");
	}

	@Test
	void should_rejectDeleteWithoutCsrf() throws ServletException, IOException {
		when(getAuthSessionUseCase.execute("session-1")).thenReturn(Optional.of(
			new RefreshTokenSession("t1", "u1", "session-1", Instant.now().plusSeconds(60), Instant.now(), null, null)
		));

		MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/api/persons/1");
		request.setCookies(new jakarta.servlet.http.Cookie("consentidos_session", "session-1"));
		MockHttpServletResponse response = new MockHttpServletResponse();

		filter.doFilter(request, response, new MockFilterChain());

		assertEquals(403, response.getStatus());
		assertTrue(response.getContentAsString().contains("CSRF validation failed"));
	}

	@Test
	void should_answerServiceUnavailable_when_sessionLookupDependencyFails() throws ServletException, IOException {
		when(getAuthSessionUseCase.execute("session-1")).thenThrow(
			AuthDependencyUnavailableException.unavailable("Session lookup unavailable")
		);

		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/persons");
		request.setCookies(new jakarta.servlet.http.Cookie("consentidos_session", "session-1"));
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		filter.doFilter(request, response, chain);

		assertEquals(503, response.getStatus());
		assertEquals(
			String.valueOf(AuthDependencyUnavailableException.DEFAULT_RETRY_AFTER_SECONDS),
			response.getHeader(HttpHeaders.RETRY_AFTER)
		);
		assertTrue(response.getContentAsString().contains(AuthDependencyUnavailableException.CLIENT_MESSAGE));
		assertNull(response.getHeader("Set-Cookie"));
		assertNull(request.getAttribute(SessionAuthenticationFilter.SESSION_ATTRIBUTE));
		assertNull(chain.getRequest());
	}

	@Test
	void should_answerServiceUnavailable_when_rawRedisFailureEscapesUseCase() throws ServletException, IOException {
		when(getAuthSessionUseCase.execute("session-1")).thenThrow(new RedisLookupException("down"));

		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/session");
		request.setCookies(new jakarta.servlet.http.Cookie("consentidos_session", "session-1"));
		MockHttpServletResponse response = new MockHttpServletResponse();

		filter.doFilter(request, response, new MockFilterChain());

		assertEquals(503, response.getStatus());
		assertEquals(
			String.valueOf(AuthDependencyUnavailableException.DEFAULT_RETRY_AFTER_SECONDS),
			response.getHeader(HttpHeaders.RETRY_AFTER)
		);
		assertTrue(response.getContentAsString().contains(AuthDependencyUnavailableException.CLIENT_MESSAGE));
	}

	/** Name contains "Redis" so infrastructure detection treats it as a store outage. */
	private static final class RedisLookupException extends RuntimeException {
		private RedisLookupException(String message) {
			super(message);
		}
	}
}
