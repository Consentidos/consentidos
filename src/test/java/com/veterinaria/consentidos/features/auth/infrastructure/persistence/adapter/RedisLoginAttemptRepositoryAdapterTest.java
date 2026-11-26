package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.repository.LoginAttemptRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class RedisLoginAttemptRepositoryAdapterTest extends LoginAttemptRepositoryContract {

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
    protected LoginAttemptRepository newRepository() {
        return new RedisLoginAttemptRepositoryAdapter(redis.client, redis.connection, redis.properties);
    }
}
