package com.veterinaria.consentidos.features.auth.presentation.support;

import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthSessionCookieProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthSessionCookieSupportTest {

	@Test
	void should_writeSecureHttpOnlySessionCookieWithoutExpiry() {
		AuthSessionCookieSupport support = new AuthSessionCookieSupport(
			new AuthSessionCookieProperties("__Host-consentidos_session", true)
		);
		MockHttpServletResponse response = new MockHttpServletResponse();

		support.write(response, "session-1");

		String setCookie = response.getHeader(HttpHeaders.SET_COOKIE);
		assertNotNull(setCookie);
		assertTrue(setCookie.contains("__Host-consentidos_session=session-1"));
		assertTrue(setCookie.contains("HttpOnly"));
		assertTrue(setCookie.contains("Secure"));
		assertTrue(setCookie.contains("SameSite=Strict"));
		assertTrue(setCookie.contains("Path=/"));
		assertFalse(setCookie.contains("Max-Age"));
		assertFalse(setCookie.contains("Expires"));
	}

	@Test
	void should_clearCookieWithZeroMaxAge() {
		AuthSessionCookieSupport support = new AuthSessionCookieSupport(
			new AuthSessionCookieProperties("consentidos_session", false)
		);
		MockHttpServletResponse response = new MockHttpServletResponse();

		support.clear(response);

		String setCookie = response.getHeader(HttpHeaders.SET_COOKIE);
		assertNotNull(setCookie);
		assertTrue(setCookie.contains("Max-Age=0"));
		assertFalse(setCookie.contains("Secure"));
	}

	@Test
	void should_ignoreMissingBlankOrForeignCookies() {
		AuthSessionCookieSupport support = new AuthSessionCookieSupport(
			new AuthSessionCookieProperties("consentidos_session", false)
		);

		assertTrue(support.read(new MockHttpServletRequest()).isEmpty());

		MockHttpServletRequest blank = new MockHttpServletRequest();
		blank.setCookies(new jakarta.servlet.http.Cookie("consentidos_session", "  "));
		assertTrue(support.read(blank).isEmpty());

		MockHttpServletRequest other = new MockHttpServletRequest();
		other.setCookies(new jakarta.servlet.http.Cookie("other", "session-1"));
		assertTrue(support.read(other).isEmpty());

		MockHttpServletRequest ok = new MockHttpServletRequest();
		ok.setCookies(new jakarta.servlet.http.Cookie("consentidos_session", "session-1"));
		assertEquals("session-1", support.read(ok).orElseThrow());
	}
}
