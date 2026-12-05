package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthTokenProperties;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

/**
 * Issues opaque session metadata (id + expiry) for Redis. No JWT library: browser auth is the
 * HttpOnly session cookie; server-side refresh ids never leave the process as compact JWTs.
 * <p>
 * Avoids jjwt CVE-2026-142242 (unbounded JWE decompression); there is no fixed jjwt release yet.
 */
@Component
public class JwtTokenServiceAdapter implements JwtTokenService {

	private final AuthTokenProperties properties;

	public JwtTokenServiceAdapter(AuthTokenProperties properties) {
		this.properties = properties;
	}

	@Override
	public SignedToken createAccessToken(AuthUser user, String sessionId) {
		Instant expiresAt = Instant.now().plusSeconds(properties.getAccessTtlSeconds());
		return new SignedToken("", expiresAt, UUID.randomUUID().toString());
	}

	@Override
	public SignedToken createRefreshToken(AuthUser user, String sessionId, String tokenId) {
		// Login stores this expiry as-is; keep it within the absolute session lifetime.
		// RefreshSessionUseCase still re-caps against issuedAt + absolute TTL on rotate.
		long ttlSeconds = Math.min(
			properties.getRefreshTtlSeconds(),
			properties.getSessionAbsoluteTtlSeconds()
		);
		Instant expiresAt = Instant.now().plusSeconds(ttlSeconds);
		return new SignedToken("", expiresAt, tokenId);
	}
}
