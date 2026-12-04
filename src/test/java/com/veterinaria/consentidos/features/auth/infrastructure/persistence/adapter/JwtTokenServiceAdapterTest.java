package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthTokenProperties;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtTokenServiceAdapterTest {

	@Test
	void createRefreshTokenShouldUseConfiguredTtlAndOpaqueId() {
		JwtTokenServiceAdapter adapter = new JwtTokenServiceAdapter(properties(900, 3600));
		AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);

		Instant before = Instant.now();
		JwtTokenService.SignedToken refresh = adapter.createRefreshToken(user, "session-1", "token-1");
		Instant after = Instant.now();

		assertEquals("token-1", refresh.tokenId());
		assertEquals("", refresh.token());
		assertTrue(!refresh.expiresAt().isBefore(before.plusSeconds(3600)));
		assertTrue(!refresh.expiresAt().isAfter(after.plusSeconds(3600)));
	}

	@Test
	void createAccessTokenShouldUseAccessTtl() {
		JwtTokenServiceAdapter adapter = new JwtTokenServiceAdapter(properties(120, 3600));
		AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);

		Instant before = Instant.now();
		JwtTokenService.SignedToken access = adapter.createAccessToken(user, "session-1");
		Instant after = Instant.now();

		assertTrue(access.tokenId() != null && !access.tokenId().isBlank());
		assertTrue(!access.expiresAt().isBefore(before.plusSeconds(120)));
		assertTrue(!access.expiresAt().isAfter(after.plusSeconds(120)));
	}

	private AuthTokenProperties properties(long accessTtlSeconds, long refreshTtlSeconds) {
		return new AuthTokenProperties(
			"consentidos-auth",
			"consentidos-web",
			accessTtlSeconds,
			refreshTtlSeconds,
			"",
			""
		);
	}
}
