package com.veterinaria.consentidos.features.auth.infrastructure.config;

import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.StatefulRedisConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PreDestroy;
import java.time.Duration;

/** Redis is required in every profile for auth sessions and login-attempt counters. */
@Configuration
public class AuthRedisConfiguration {

    private RedisClient redisClient;
    private StatefulRedisConnection<String, String> redisConnection;

    @Bean
    public RedisClient redisClient(RedisAuthProperties properties) {
        if (properties.getHost() == null || properties.getHost().isBlank()) {
            throw new IllegalStateException("AUTH_REDIS_HOST is required (auth sessions live in Redis only)");
        }

        RedisURI.Builder builder = RedisURI.Builder.redis(properties.getHost(), properties.getPort())
            .withDatabase(properties.getDatabase())
            .withTimeout(Duration.ofSeconds(properties.getTimeoutSeconds()));

        if (properties.isSsl()) {
            builder.withSsl(true);
        }

        String username = properties.getUsername();
        String password = properties.getPassword() == null ? "" : properties.getPassword();
        if (username != null && !username.isBlank()) {
            builder.withAuthentication(username, password);
        } else if (!password.isBlank()) {
            builder.withPassword(password.toCharArray());
        }

        this.redisClient = RedisClient.create(builder.build());
        return this.redisClient;
    }

    @Bean
    public StatefulRedisConnection<String, String> redisConnection(RedisClient redisClient) {
        this.redisConnection = redisClient.connect();
        return this.redisConnection;
    }

    @PreDestroy
    public void shutdown() {
        if (redisConnection != null) {
            redisConnection.close();
        }
        if (redisClient != null) {
            redisClient.shutdown();
        }
    }
}


