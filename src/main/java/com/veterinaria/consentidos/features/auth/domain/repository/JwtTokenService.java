package com.veterinaria.consentidos.features.auth.domain.repository;

import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;

import java.time.Instant;

/**
 * Server-side session token metadata (opaque id + expiry). Not a browser-facing JWT issuer.
 */
public interface JwtTokenService {

	SignedToken createAccessToken(AuthUser user, String sessionId);

	SignedToken createRefreshToken(AuthUser user, String sessionId, String tokenId);

	record SignedToken(String token, Instant expiresAt, String tokenId) {
	}
}
