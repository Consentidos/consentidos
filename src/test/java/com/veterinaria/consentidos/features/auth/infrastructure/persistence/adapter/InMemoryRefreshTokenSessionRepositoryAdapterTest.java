package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

class InMemoryRefreshTokenSessionRepositoryAdapterTest {

    @Test
    void shouldSaveFindAndRevokeSession() {
        InMemoryRefreshTokenSessionRepositoryAdapter repository = new InMemoryRefreshTokenSessionRepositoryAdapter();
        RefreshTokenSession session = new RefreshTokenSession(
            "token-1", "user-1", "session-1", Instant.now().plusSeconds(300), Instant.now(), null, null
        );

        repository.save(session);

        assertTrue(repository.findByTokenId("token-1").isPresent());
        assertTrue(repository.findActiveByUserId("user-1").isPresent());

        repository.revoke("token-1", "logout");

        RefreshTokenSession revoked = repository.findByTokenId("token-1").orElseThrow();
        assertNotNull(revoked.revokedAt());
        assertEquals("logout", revoked.revokedReason());
        assertTrue(repository.findActiveByUserId("user-1").isEmpty());
    }

    @Test
    void rotateIfActiveShouldRotateAndSwitchActiveToken() {
        InMemoryRefreshTokenSessionRepositoryAdapter repository = new InMemoryRefreshTokenSessionRepositoryAdapter();
        RefreshTokenSession current = new RefreshTokenSession(
            "token-1", "user-1", "session-1", Instant.now().plusSeconds(300), Instant.now(), null, null
        );
        RefreshTokenSession next = new RefreshTokenSession(
            "token-2", "user-1", "session-1", Instant.now().plusSeconds(600), Instant.now(), null, null
        );
        repository.save(current);

        boolean rotated = repository.rotateIfActive("user-1", "token-1", next, "rotated");

        assertTrue(rotated);
        assertEquals("token-2", repository.findActiveByUserId("user-1").orElseThrow().tokenId());
        assertTrue(repository.findByTokenId("token-1").orElseThrow().isRevoked());
    }

    @Test
    void rotateIfActiveShouldFailWhenTokenIsNotActive() {
        InMemoryRefreshTokenSessionRepositoryAdapter repository = new InMemoryRefreshTokenSessionRepositoryAdapter();
        RefreshTokenSession current = new RefreshTokenSession(
            "token-1", "user-1", "session-1", Instant.now().plusSeconds(300), Instant.now(), null, null
        );
        RefreshTokenSession other = new RefreshTokenSession(
            "token-9", "user-1", "session-1", Instant.now().plusSeconds(300), Instant.now(), null, null
        );
        RefreshTokenSession next = new RefreshTokenSession(
            "token-2", "user-1", "session-1", Instant.now().plusSeconds(600), Instant.now(), null, null
        );
        repository.save(current);
        repository.save(other);

        boolean rotated = repository.rotateIfActive("user-1", "token-1", next, "rotated");

        assertFalse(rotated);
        assertTrue(repository.findByTokenId("token-2").isEmpty());
    }

    @Test
    void rotateIfActiveShouldAllowSingleWinnerUnderConcurrency() throws Exception {
        InMemoryRefreshTokenSessionRepositoryAdapter repository = new InMemoryRefreshTokenSessionRepositoryAdapter();
        RefreshTokenSession current = new RefreshTokenSession(
            "token-1", "user-1", "session-1", Instant.now().plusSeconds(300), Instant.now(), null, null
        );
        repository.save(current);

        CountDownLatch latch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Boolean>> jobs = new ArrayList<>();
            jobs.add(() -> {
                latch.await();
                return repository.rotateIfActive(
                    "user-1",
                    "token-1",
                    new RefreshTokenSession("token-2", "user-1", "session-1", Instant.now().plusSeconds(600), Instant.now(), null, null),
                    "rotated"
                );
            });
            jobs.add(() -> {
                latch.await();
                return repository.rotateIfActive(
                    "user-1",
                    "token-1",
                    new RefreshTokenSession("token-3", "user-1", "session-1", Instant.now().plusSeconds(600), Instant.now(), null, null),
                    "rotated"
                );
            });

            List<Future<Boolean>> results = new ArrayList<>();
            results.add(executor.submit(jobs.get(0)));
            results.add(executor.submit(jobs.get(1)));
            latch.countDown();

            int winners = 0;
            for (Future<Boolean> result : results) {
                if (result.get()) {
                    winners++;
                }
            }

            assertEquals(1, winners);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void rotateIfActiveShouldFailForRevokedOrExpiredCurrentToken() {
        InMemoryRefreshTokenSessionRepositoryAdapter repository = new InMemoryRefreshTokenSessionRepositoryAdapter();
        RefreshTokenSession expired = new RefreshTokenSession(
            "token-exp", "user-1", "session-1", Instant.now().minusSeconds(1), Instant.now().minusSeconds(120), null, null
        );
        repository.save(expired);

        boolean rotatedExpired = repository.rotateIfActive(
            "user-1",
            "token-exp",
            new RefreshTokenSession("token-next", "user-1", "session-1", Instant.now().plusSeconds(600), Instant.now(), null, null),
            "rotated"
        );
        assertFalse(rotatedExpired);

        RefreshTokenSession valid = new RefreshTokenSession(
            "token-valid", "user-1", "session-1", Instant.now().plusSeconds(300), Instant.now(), null, null
        );
        repository.save(valid);
        repository.revoke("token-valid", "logout");

        boolean rotatedRevoked = repository.rotateIfActive(
            "user-1",
            "token-valid",
            new RefreshTokenSession("token-next-2", "user-1", "session-1", Instant.now().plusSeconds(600), Instant.now(), null, null),
            "rotated"
        );
        assertFalse(rotatedRevoked);
    }
}


