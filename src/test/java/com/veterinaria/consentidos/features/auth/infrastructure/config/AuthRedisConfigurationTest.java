package com.veterinaria.consentidos.features.auth.infrastructure.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthRedisConfigurationTest {

    @Test
    void missingHostShouldNameItsVariable() {
        RedisAuthProperties properties = new RedisAuthProperties("", 6379, "", "", true, 0, 10, "consentidos:auth");

        IllegalStateException error = assertThrows(
            IllegalStateException.class, () -> new AuthRedisConfiguration().redisClient(properties));

        assertTrue(error.getMessage().contains("AUTH_REDIS_HOST"), error.getMessage());
    }
}
