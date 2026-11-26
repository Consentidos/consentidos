package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthTokenProperties;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class JwtTokenServiceAdapterTest {

    @Test
    void shouldCreateAndParseRefreshToken() throws Exception {
        KeyPair keyPair = generateRsaKeyPair();
        JwtTokenServiceAdapter adapter = new JwtTokenServiceAdapter(properties("consentidos-web", keyPair));
        adapter.initKeyCache();

        AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);
        JwtTokenService.SignedToken refresh = adapter.createRefreshToken(user, "session-1", "token-1");

        JwtTokenService.ParsedRefreshToken parsed = adapter.parseRefreshToken(refresh.token());

        assertEquals("user-1", parsed.userId());
        assertEquals("session-1", parsed.sessionId());
        assertEquals("token-1", parsed.tokenId());
        assertTrue(parsed.expiresAt().isAfter(Instant.now()));
    }

    @Test
    void shouldRejectAccessTokenInRefreshParser() throws Exception {
        KeyPair keyPair = generateRsaKeyPair();
        JwtTokenServiceAdapter adapter = new JwtTokenServiceAdapter(properties("consentidos-web", keyPair));
        adapter.initKeyCache();

        AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);
        JwtTokenService.SignedToken access = adapter.createAccessToken(user, "session-1");

        assertThrows(SecurityException.class, () -> adapter.parseRefreshToken(access.token()));
    }

    @Test
    void shouldRejectTokenWithWrongAudience() throws Exception {
        KeyPair keyPair = generateRsaKeyPair();

        JwtTokenServiceAdapter issuerAdapter = new JwtTokenServiceAdapter(properties("aud-issuer", keyPair));
        issuerAdapter.initKeyCache();

        JwtTokenServiceAdapter validatorAdapter = new JwtTokenServiceAdapter(properties("aud-validator", keyPair));
        validatorAdapter.initKeyCache();

        AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);
        JwtTokenService.SignedToken refresh = issuerAdapter.createRefreshToken(user, "session-1", "token-1");

        assertThrows(SecurityException.class, () -> validatorAdapter.parseRefreshToken(refresh.token()));
    }

    @Test
    void shouldFailOnInvalidPem() {
        AuthTokenProperties properties = new AuthTokenProperties(
            "issuer",
            "aud",
            60,
            120,
            "invalid-private",
            "invalid-public"
        );

        JwtTokenServiceAdapter adapter = new JwtTokenServiceAdapter(properties);
        assertThrows(IllegalStateException.class, adapter::initKeyCache);
    }

    @Test
    void missingPrivateKeyShouldNameItsVariable() throws Exception {
        KeyPair keyPair = generateRsaKeyPair();
        AuthTokenProperties properties = new AuthTokenProperties(
            "issuer", "aud", 60, 120, "",
            Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded())
        );

        IllegalStateException error = assertThrows(
            IllegalStateException.class, new JwtTokenServiceAdapter(properties)::initKeyCache);

        assertTrue(error.getMessage().contains("AUTH_TOKEN_PRIVATE_KEY_PEM"), error.getMessage());
    }

    @Test
    void missingPublicKeyShouldNameItsVariable() throws Exception {
        KeyPair keyPair = generateRsaKeyPair();
        AuthTokenProperties properties = new AuthTokenProperties(
            "issuer", "aud", 60, 120,
            Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded()), ""
        );

        IllegalStateException error = assertThrows(
            IllegalStateException.class, new JwtTokenServiceAdapter(properties)::initKeyCache);

        assertTrue(error.getMessage().contains("AUTH_TOKEN_PUBLIC_KEY_PEM"), error.getMessage());
    }

    private AuthTokenProperties properties(String audience, KeyPair keyPair) {
        return new AuthTokenProperties(
            "consentidos-auth",
            audience,
            900,
            3600,
            Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded()),
            Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded())
        );
    }

    private KeyPair generateRsaKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }
}

