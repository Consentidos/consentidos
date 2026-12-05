package com.veterinaria.consentidos.features.auth.infrastructure.config;

import io.lettuce.core.RedisClient;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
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

    @Test
    void should_buildClientWithSslAndUsername() {
        AuthRedisConfiguration configuration = new AuthRedisConfiguration();
        RedisAuthProperties properties = new RedisAuthProperties(
            "127.0.0.1", 6379, "auth-user", "secret", true, 1, 5, "consentidos:auth"
        );

        RedisClient client = configuration.redisClient(properties);
        assertNotNull(client);
        configuration.shutdown();
    }

    @Test
    void should_buildClientWithPasswordOnly() {
        AuthRedisConfiguration configuration = new AuthRedisConfiguration();
        RedisAuthProperties properties = new RedisAuthProperties(
            "127.0.0.1", 6379, "", "secret", false, 0, 5, "consentidos:auth"
        );

        RedisClient client = configuration.redisClient(properties);
        assertNotNull(client);
        configuration.shutdown();
    }
}
