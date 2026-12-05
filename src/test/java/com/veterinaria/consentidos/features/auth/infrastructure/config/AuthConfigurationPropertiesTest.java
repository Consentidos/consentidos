package com.veterinaria.consentidos.features.auth.infrastructure.config;

import org.junit.jupiter.api.Test;

import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicies;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthConfigurationPropertiesTest {

    @Test
    void authTokenPropertiesShouldFallbackToDefaultsWhenBlankOrInvalid() {
        AuthTokenProperties properties = new AuthTokenProperties("", "", 0, -1, 0, null, null);

        assertEquals("consentidos-auth", properties.getIssuer());
        assertEquals("consentidos-web", properties.getAudience());
        assertEquals(900L, properties.getAccessTtlSeconds());
        assertEquals(604800L, properties.getRefreshTtlSeconds());
        assertEquals(604800L, properties.getSessionAbsoluteTtlSeconds());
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
        assertTrue(
            properties.getClientIds().getClass().getName().contains("ImmutableCollections"),
            "clientIds must be an unmodifiable list"
        );
        assertTrue(
            properties.getAllowedDomains().getClass().getName().contains("ImmutableCollections"),
            "allowedDomains must be an unmodifiable list"
        );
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
        AuthLoginAttemptProperties properties = new AuthLoginAttemptProperties(0, -1, 0, 0);

        assertEquals(3, properties.getMaxAttempts());
        assertEquals(120L, properties.getWindowSeconds());
        assertEquals(900L, properties.getLockoutSeconds());
        assertEquals(20, properties.getAddressMaxAttempts());
    }

    @Test
    void loginAttemptPoliciesShouldUseTheAddressThresholdForAddressesAndTheOtherForAccounts() {
        LoginAttemptPolicies policies = new LoginAttemptPolicyConfiguration()
            .loginAttemptPolicies(new AuthLoginAttemptProperties(3, 120, 900, 20));

        assertEquals(20, policies.address().maxAttempts());
        assertEquals(3, policies.account().maxAttempts());
        assertEquals(Duration.ofSeconds(120), policies.address().window());
        assertEquals(Duration.ofSeconds(900), policies.account().lockout());
    }

    @Test
    void sessionCookiePropertiesShouldFallbackToHostPrefixedNameWhenBlank() {
        AuthSessionCookieProperties properties = new AuthSessionCookieProperties("  ", true);

        assertEquals("__Host-consentidos_session", properties.getCookieName());
        assertTrue(properties.isCookieSecure());
    }

    @Test
    void csrfPropertiesShouldFallbackWhenBlank() {
        AuthCsrfProperties properties = new AuthCsrfProperties("  ", "  ");

        assertEquals("X-Token-CSRF", properties.getHeaderName());
        assertEquals("1", properties.getHeaderValue());
    }

    @Test
    void authPropertiesConfigurationShouldBeConstructible() {
        assertDoesNotThrow(AuthPropertiesConfiguration::new);
    }
}


