package com.veterinaria.consentidos.features.auth.presentation.support;

import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthSessionCookieProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;

/**
 * Emits and reads the opaque HttpOnly session cookie (browser credential).
 */
@Component
public class AuthSessionCookieSupport {

	private final AuthSessionCookieProperties properties;

	public AuthSessionCookieSupport(AuthSessionCookieProperties properties) {
		this.properties = properties;
	}

	public String cookieName() {
		return properties.getCookieName();
	}

	public void write(HttpServletResponse response, String sessionId, Instant sessionExpiresAt) {
		long maxAgeSeconds = Math.max(1L, Duration.between(Instant.now(), sessionExpiresAt).getSeconds());
		response.addHeader(HttpHeaders.SET_COOKIE, buildCookie(sessionId, maxAgeSeconds).toString());
	}

	public void clear(HttpServletResponse response) {
		response.addHeader(HttpHeaders.SET_COOKIE, buildCookie("", 0).toString());
	}

	public Optional<String> read(HttpServletRequest request) {
		Cookie[] cookies = request.getCookies();
		if (cookies == null || cookies.length == 0) {
			return Optional.empty();
		}
		return Arrays.stream(cookies)
			.filter(cookie -> properties.getCookieName().equals(cookie.getName()))
			.map(Cookie::getValue)
			.filter(value -> value != null && !value.isBlank())
			.findFirst();
	}

	private ResponseCookie buildCookie(String value, long maxAgeSeconds) {
		return ResponseCookie.from(properties.getCookieName(), value)
			.httpOnly(true)
			.secure(properties.isSecure())
			.sameSite("Strict")
			.path("/")
			.maxAge(maxAgeSeconds)
			.build();
	}
}
