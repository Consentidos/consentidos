package com.veterinaria.consentidos.features.auth.presentation.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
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
	private RefreshTokenSessionRepository refreshTokenSessionRepository =
		mock(RefreshTokenSessionRepository.class);

	private SessionAuthenticationFilter filter;

	@BeforeEach
	void setUp() {
		AuthSessionCookieSupport cookies = new AuthSessionCookieSupport(
			new AuthSessionCookieProperties("consentidos_session", false)
		);
		AuthCsrfSupport csrf = new AuthCsrfSupport(new AuthCsrfProperties("X-Token-CSRF", "1"));
		filter = new SessionAuthenticationFilter(refreshTokenSessionRepository, cookies, csrf, new ObjectMapper());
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
		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(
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
		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(session));

		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/persons");
		request.setCookies(new jakarta.servlet.http.Cookie("consentidos_session", "session-1"));
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		filter.doFilter(request, response, chain);

		assertEquals(200, response.getStatus());
		assertNotNull(request.getAttribute(SessionAuthenticationFilter.SESSION_ATTRIBUTE));
	}

	@Test
	void should_skipOptionsAndAuthControllerMutations() throws ServletException, IOException {
		assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("OPTIONS", "/api/persons")));
		assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/auth/login")));
		assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/auth/refresh")));
		assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/auth/logout")));
		assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("GET", "/api/health")));
	}

	@Test
	void should_clearCookieAndReject_when_sessionUnknown() throws ServletException, IOException {
		when(refreshTokenSessionRepository.findActiveBySessionId("gone")).thenReturn(Optional.empty());

		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/persons");
		request.setCookies(new jakarta.servlet.http.Cookie("consentidos_session", "gone"));
		MockHttpServletResponse response = new MockHttpServletResponse();

		filter.doFilter(request, response, new MockFilterChain());

		assertEquals(401, response.getStatus());
		String setCookie = response.getHeader("Set-Cookie");
		assertNotNull(setCookie);
		assertTrue(setCookie.contains("Max-Age=0"));
		assertNull(request.getAttribute(SessionAuthenticationFilter.SESSION_ATTRIBUTE));
	}

	@Test
	void should_passAuthenticatedMutation_when_csrfPresent() throws ServletException, IOException {
		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(
			new RefreshTokenSession("t1", "u1", "session-1", Instant.now().plusSeconds(60), Instant.now(), null, null)
		));

		MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/api/persons/1");
		request.setCookies(new jakarta.servlet.http.Cookie("consentidos_session", "session-1"));
		request.addHeader("X-Token-CSRF", "1");
		MockHttpServletResponse response = new MockHttpServletResponse();

		filter.doFilter(request, response, new MockFilterChain());

		assertEquals(200, response.getStatus());
		assertNotNull(request.getAttribute(SessionAuthenticationFilter.SESSION_ATTRIBUTE));
		verify(refreshTokenSessionRepository).findActiveBySessionId("session-1");
	}

	@Test
	void should_rejectDeleteWithoutCsrf() throws ServletException, IOException {
		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(
			new RefreshTokenSession("t1", "u1", "session-1", Instant.now().plusSeconds(60), Instant.now(), null, null)
		));

		MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/api/persons/1");
		request.setCookies(new jakarta.servlet.http.Cookie("consentidos_session", "session-1"));
		MockHttpServletResponse response = new MockHttpServletResponse();

		filter.doFilter(request, response, new MockFilterChain());

		assertEquals(403, response.getStatus());
		assertTrue(response.getContentAsString().contains("CSRF validation failed"));
	}
}
