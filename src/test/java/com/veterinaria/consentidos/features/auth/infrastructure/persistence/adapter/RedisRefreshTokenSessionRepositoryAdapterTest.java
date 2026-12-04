package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    void aRevokedSessionStillLinkedAsActiveShouldNotBeReportedAsActive() {
        Instant now = Instant.now();
        redis.connection.sync().hset("test:refresh:session:token-1", Map.of(
            "tokenId", "token-1",
            "userId", "user-1",
            "sessionId", "session-1",
            "expiresAt", now.plusSeconds(300).toString(),
            "issuedAt", now.toString(),
            "revokedAt", now.toString(),
            "revokedReason", "legacy"
        ));
        redis.connection.sync().set("test:refresh:active-user:user-1", "token-1");

        assertTrue(newRepository().findActiveByUserId("user-1").isEmpty());
    }

    @Test
    void findActiveBySessionIdShouldRejectAndClearStaleBySessionIndex() {
        Instant now = Instant.now();
        redis.connection.sync().hset("test:refresh:session:token-stale", Map.of(
            "tokenId", "token-stale",
            "userId", "user-stale",
            "sessionId", "session-stale",
            "expiresAt", now.plusSeconds(300).toString(),
            "issuedAt", now.toString(),
            "revokedAt", "",
            "revokedReason", ""
        ));
        redis.connection.sync().hset("test:refresh:session:token-winner", Map.of(
            "tokenId", "token-winner",
            "userId", "user-stale",
            "sessionId", "session-winner",
            "expiresAt", now.plusSeconds(300).toString(),
            "issuedAt", now.toString(),
            "revokedAt", "",
            "revokedReason", ""
        ));
        redis.connection.sync().set("test:refresh:active-user:user-stale", "token-winner");
        redis.connection.sync().set("test:refresh:by-session:session-stale", "token-stale");
        redis.connection.sync().set("test:refresh:by-session:session-winner", "token-winner");

        RefreshTokenSessionRepository repository = newRepository();

        assertTrue(repository.findActiveBySessionId("session-stale").isEmpty());
        assertNull(redis.connection.sync().get("test:refresh:by-session:session-stale"));
        assertEquals(
            "token-winner",
            repository.findActiveBySessionId("session-winner").map(RefreshTokenSession::tokenId).orElse("none")
        );
    }

    @Override
    protected RefreshTokenSessionRepository newRepository() {
        return new RedisRefreshTokenSessionRepositoryAdapter(redis.client, redis.connection, redis.properties);
    }
}
