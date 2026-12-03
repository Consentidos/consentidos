package com.veterinaria.consentidos.features.auth.infrastructure.config;

import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@Getter
@ConfigurationProperties(prefix = "auth.session")
public class AuthSessionCookieProperties {

	private final String cookieName;
	private final boolean secure;

	public AuthSessionCookieProperties(
		@DefaultValue("__Host-consentidos_session") String cookieName,
		@DefaultValue("true") boolean secure
	) {
		this.cookieName = blankToDefault(cookieName, "__Host-consentidos_session");
		this.secure = secure;
	}

	private static String blankToDefault(String value, String fallback) {
		return value == null || value.isBlank() ? fallback : value.trim();
	}
}
