package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class RedisRefreshTokenSessionRepositoryAdapterTest extends RefreshTokenSessionRepositoryContract {

    @Container
    private static final GenericContainer<?> REDIS = RedisTestConnection.container();

    private RedisTestConnection redis;

    @BeforeEach
    void connect() {
        redis = new RedisTestConnection(REDIS);
    }

    @AfterEach
    void disconnect() {
        redis.close();
    }

    @Override
    protected RefreshTokenSessionRepository newRepository() {
        return new RedisRefreshTokenSessionRepositoryAdapter(redis.client, redis.connection, redis.properties);
    }
}
