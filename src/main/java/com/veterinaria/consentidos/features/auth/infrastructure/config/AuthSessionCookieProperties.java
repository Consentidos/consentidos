package com.veterinaria.consentidos.features.auth.infrastructure.config;

import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.lang.Nullable;

@Getter
@ConfigurationProperties(prefix = "auth.session")
public class AuthSessionCookieProperties {

	private static final String DEFAULT_COOKIE_NAME = "__Host-consentidos_session";

	private final String cookieName;
	private final boolean cookieSecure;

	public AuthSessionCookieProperties(
		@DefaultValue(DEFAULT_COOKIE_NAME) @Nullable String cookieName,
		@DefaultValue("true") boolean cookieSecure
	) {
		this.cookieName = cookieName == null || cookieName.isBlank() ? DEFAULT_COOKIE_NAME : cookieName.trim();
		this.cookieSecure = cookieSecure;
	}
}
