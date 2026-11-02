package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptState;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class InMemoryLoginAttemptRepositoryAdapterTest {

    private static final LoginAttemptPolicy POLICY = new LoginAttemptPolicy(
        3,
        Duration.ofSeconds(120),
        Duration.ofSeconds(900)
    );

    @Test
    void registerFailureShouldPersistAttemptAndHashMetadata() {
        InMemoryLoginAttemptRepositoryAdapter repository = new InMemoryLoginAttemptRepositoryAdapter();

        repository.registerFailure("user-1:device-1", "user-1", "device-1", "1.2.3.4", "Mozilla", POLICY);

        LoginAttemptState state = repository.findByKey("user-1:device-1").orElseThrow();
        assertEquals(1, state.attempts());
        assertEquals("user-1", state.userHint());
        assertEquals("device-1", state.deviceId());
        assertNotNull(state.ipHash());
        assertNotNull(state.userAgentHash());
        assertNotEquals("1.2.3.4", state.ipHash());
        assertNotEquals("Mozilla", state.userAgentHash());
    }

    @Test
    void registerFailureShouldBlockAfterMaxAttempts() {
        InMemoryLoginAttemptRepositoryAdapter repository = new InMemoryLoginAttemptRepositoryAdapter();

        repository.registerFailure("user-1:device-1", "user-1", "device-1", "1.2.3.4", "Mozilla", POLICY);
        repository.registerFailure("user-1:device-1", "user-1", "device-1", "1.2.3.4", "Mozilla", POLICY);
        repository.registerFailure("user-1:device-1", "user-1", "device-1", "1.2.3.4", "Mozilla", POLICY);

        LoginAttemptState state = repository.findByKey("user-1:device-1").orElseThrow();
        assertEquals(3, state.attempts());
        assertNotNull(state.blockedUntil());
        assertTrue(state.isBlocked(java.time.Instant.now()));
    }

    @Test
    void clearShouldDeleteAttemptState() {
        InMemoryLoginAttemptRepositoryAdapter repository = new InMemoryLoginAttemptRepositoryAdapter();

        repository.registerFailure("user-1:device-1", "user-1", "device-1", "1.2.3.4", "Mozilla", POLICY);
        repository.clear("user-1:device-1");

        assertTrue(repository.findByKey("user-1:device-1").isEmpty());
    }
}

