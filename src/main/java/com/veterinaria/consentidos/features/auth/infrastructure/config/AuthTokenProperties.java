package com.veterinaria.consentidos.features.auth.infrastructure.config;

import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@Getter
@ConfigurationProperties(prefix = "auth.token")
public class AuthTokenProperties {

	private final String issuer;
	private final String audience;
	private final long accessTtlSeconds;
	private final long refreshTtlSeconds;
	private final long sessionAbsoluteTtlSeconds;
	private final String privateKeyPem;
	private final String publicKeyPem;

	public AuthTokenProperties(
		@DefaultValue("consentidos-auth") String issuer,
		@DefaultValue("consentidos-web") String audience,
		@DefaultValue("900") long accessTtlSeconds,
		@DefaultValue("604800") long refreshTtlSeconds,
		@DefaultValue("604800") long sessionAbsoluteTtlSeconds,
		@DefaultValue("") String privateKeyPem,
		@DefaultValue("") String publicKeyPem
	) {
		this.issuer = defaultIfBlank(issuer, "consentidos-auth");
		this.audience = defaultIfBlank(audience, "consentidos-web");
		this.accessTtlSeconds = positiveOrDefault(accessTtlSeconds, 900L);
		this.refreshTtlSeconds = positiveOrDefault(refreshTtlSeconds, 604800L);
		this.sessionAbsoluteTtlSeconds = positiveOrDefault(sessionAbsoluteTtlSeconds, 604800L);
		this.privateKeyPem = privateKeyPem == null ? "" : privateKeyPem;
		this.publicKeyPem = publicKeyPem == null ? "" : publicKeyPem;
	}

	private String defaultIfBlank(String value, String fallback) {
		return value == null || value.isBlank() ? fallback : value;
	}

	private long positiveOrDefault(long value, long fallback) {
		return value > 0 ? value : fallback;
	}
}
