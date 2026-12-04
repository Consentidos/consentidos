package com.veterinaria.consentidos.features.auth.presentation.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/** Session probe for SPA boot. Does not echo the cookie credential into JSON. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuthSessionProbeResponseDto(
	boolean authenticated,
	Instant sessionExpiresAt
) {
	public static AuthSessionProbeResponseDto of(Instant sessionExpiresAt) {
		return new AuthSessionProbeResponseDto(true, sessionExpiresAt);
	}
}
