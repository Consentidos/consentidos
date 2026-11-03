package com.veterinaria.consentidos.features.auth.infrastructure.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AuthConfigurationPropertiesTest {

    @Test
    void authTokenPropertiesShouldFallbackToDefaultsWhenBlankOrInvalid() {
        AuthTokenProperties properties = new AuthTokenProperties("", "", 0, -1, null, null);

        assertEquals("consentidos-auth", properties.getIssuer());
        assertEquals("consentidos-web", properties.getAudience());
        assertEquals(900L, properties.getAccessTtlSeconds());
        assertEquals(604800L, properties.getRefreshTtlSeconds());
        assertEquals("", properties.getPrivateKeyPem());
        assertEquals("", properties.getPublicKeyPem());
    }

    @Test
    void googleAuthPropertiesShouldTrimAndFilterValues() {
        GoogleAuthProperties properties = new GoogleAuthProperties(
            List.of(" client-a ", "", "   ", "client-b"),
            List.of(" gmail.com ", "", "corp.local")
        );

        assertEquals(List.of("client-a", "client-b"), properties.getClientIds());
        assertEquals(List.of("gmail.com", "corp.local"), properties.getAllowedDomains());
        assertThrows(UnsupportedOperationException.class, () -> properties.getClientIds().add("new-client"));
    }

    @Test
    void redisAuthPropertiesShouldApplySafeDefaults() {
        RedisAuthProperties properties = new RedisAuthProperties(
            null,
            0,
            null,
            null,
            true,
            -1,
            0,
            ""
        );

        assertEquals("", properties.getHost());
        assertEquals(6379, properties.getPort());
        assertEquals("", properties.getUsername());
        assertEquals("", properties.getPassword());
        assertEquals(0, properties.getDatabase());
        assertEquals(10L, properties.getTimeoutSeconds());
        assertEquals("consentidos:auth", properties.getKeyPrefix());
    }

    @Test
    void loginAttemptPropertiesShouldApplySafeDefaults() {
        AuthLoginAttemptProperties properties = new AuthLoginAttemptProperties(0, -1, 0);

        assertEquals(3, properties.getMaxAttempts());
        assertEquals(120L, properties.getWindowSeconds());
        assertEquals(900L, properties.getLockoutSeconds());
    }
}


