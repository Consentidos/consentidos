package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthRedisConfiguration;
import com.veterinaria.consentidos.features.auth.infrastructure.config.RedisAuthProperties;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * A clean Redis database reached through the production {@link AuthRedisConfiguration}.
 */
final class RedisTestConnection implements AutoCloseable {

    private static final int REDIS_PORT = 6379;

    final RedisAuthProperties properties;
    final RedisClient client;
    final StatefulRedisConnection<String, String> connection;
    private final AuthRedisConfiguration configuration = new AuthRedisConfiguration();

    static GenericContainer<?> container() {
        return new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine")).withExposedPorts(REDIS_PORT);
    }

    RedisTestConnection(GenericContainer<?> redis) {
        properties = new RedisAuthProperties(
            redis.getHost(), redis.getMappedPort(REDIS_PORT), "", "", false, 0, 5, "test"
        );
        client = configuration.redisClient(properties);
        connection = configuration.redisConnection(client);
        connection.sync().flushdb();
    }

    @Override
    public void close() {
        configuration.shutdown();
    }
}
