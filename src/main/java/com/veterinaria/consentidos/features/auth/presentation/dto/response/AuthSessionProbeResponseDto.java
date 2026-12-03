package com.veterinaria.consentidos.features.auth.presentation.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuthSessionProbeResponseDto(
	boolean authenticated,
	String sessionId,
	Instant sessionExpiresAt
) {
	public static AuthSessionProbeResponseDto of(String sessionId, Instant sessionExpiresAt) {
		return new AuthSessionProbeResponseDto(true, sessionId, sessionExpiresAt);
	}
}
