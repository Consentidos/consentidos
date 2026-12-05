package com.veterinaria.consentidos.features.auth.infrastructure.config;

import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.lang.Nullable;

@Getter
@ConfigurationProperties(prefix = "auth.csrf")
public class AuthCsrfProperties {

	private final String headerName;
	private final String headerValue;

	public AuthCsrfProperties(
		@DefaultValue("X-Token-CSRF") @Nullable String headerName,
		@DefaultValue("1") @Nullable String headerValue
	) {
		this.headerName = blankToDefault(headerName, "X-Token-CSRF");
		this.headerValue = blankToDefault(headerValue, "1");
	}

	private static String blankToDefault(String value, String fallback) {
		return value == null || value.isBlank() ? fallback : value.trim();
	}
}
