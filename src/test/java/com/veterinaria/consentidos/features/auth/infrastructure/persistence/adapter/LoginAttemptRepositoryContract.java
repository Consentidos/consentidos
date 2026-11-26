package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptState;
import com.veterinaria.consentidos.features.auth.domain.repository.LoginAttemptRepository;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Behavior every {@link LoginAttemptRepository} adapter must honor.
 */
abstract class LoginAttemptRepositoryContract {

    private static final LoginAttemptPolicy POLICY = new LoginAttemptPolicy(
        3,
        Duration.ofSeconds(120),
        Duration.ofSeconds(900)
    );

    protected abstract LoginAttemptRepository newRepository();

    private static void fail(LoginAttemptRepository repository) {
        repository.registerFailure("user-1:device-1", "user-1", "device-1", "1.2.3.4", "Mozilla", POLICY);
    }

    @Test
    void unknownKeyShouldHaveNoState() {
        assertTrue(newRepository().findByKey("missing").isEmpty());
    }

    @Test
    void registerFailureShouldPersistAttemptAndHashMetadata() {
        LoginAttemptRepository repository = newRepository();

        fail(repository);

        LoginAttemptState state = repository.findByKey("user-1:device-1").orElseThrow();
        assertEquals(1, state.attempts());
        assertEquals("user-1", state.userHint());
        assertEquals("device-1", state.deviceId());
        assertNotNull(state.ipHash());
        assertNotNull(state.userAgentHash());
        assertNotEquals("1.2.3.4", state.ipHash());
        assertNotEquals("Mozilla", state.userAgentHash());
        assertNull(state.blockedUntil());
    }

    @Test
    void registerFailureShouldBlockAfterMaxAttempts() {
        LoginAttemptRepository repository = newRepository();

        fail(repository);
        fail(repository);
        fail(repository);

        LoginAttemptState state = repository.findByKey("user-1:device-1").orElseThrow();
        assertEquals(3, state.attempts());
        assertNotNull(state.blockedUntil());
        assertTrue(state.isBlocked(Instant.now()));
    }

    @Test
    void concurrentFailuresShouldAllBeCounted() throws Exception {
        LoginAttemptRepository repository = newRepository();
        LoginAttemptPolicy generous = new LoginAttemptPolicy(100, Duration.ofSeconds(120), Duration.ofSeconds(900));
        int threads = 4;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    repository.registerFailure("user-1:device-1", "user-1", "device-1", "1.2.3.4", "Mozilla", generous);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> result : results) {
                result.get();
            }
        } finally {
            executor.shutdownNow();
        }

        assertEquals(threads, repository.findByKey("user-1:device-1").orElseThrow().attempts());
    }

    @Test
    void clearShouldDeleteAttemptState() {
        LoginAttemptRepository repository = newRepository();

        fail(repository);
        repository.clear("user-1:device-1");

        assertTrue(repository.findByKey("user-1:device-1").isEmpty());
    }
}
