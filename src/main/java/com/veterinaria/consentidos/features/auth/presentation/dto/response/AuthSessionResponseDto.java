package com.veterinaria.consentidos.features.auth.presentation.dto.response;

import java.time.Instant;

public record AuthSessionResponseDto(
	String sessionId,
	Instant sessionExpiresAt
) {
}
