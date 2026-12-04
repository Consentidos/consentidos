package com.veterinaria.consentidos.features.auth.presentation.dto.response;

import java.time.Instant;

/** Browser-facing session meta. The opaque session id stays only in the HttpOnly cookie. */
public record AuthSessionResponseDto(
	Instant sessionExpiresAt
) {
}
