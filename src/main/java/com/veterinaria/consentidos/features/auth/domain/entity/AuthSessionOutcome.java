package com.veterinaria.consentidos.features.auth.domain.entity;

import java.time.Instant;

/** Server-side login/refresh result exposed to HTTP as session meta only (never JWT strings). */
public record AuthSessionOutcome(
	String sessionId,
	Instant sessionExpiresAt
) {
}
