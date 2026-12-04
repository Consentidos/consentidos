package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Behavior every {@link RefreshTokenSessionRepository} adapter must honor.
 */
abstract class RefreshTokenSessionRepositoryContract {

    private static final int CONCURRENT_REPETITIONS = 1000;

    protected abstract RefreshTokenSessionRepository newRepository();

    private static RefreshTokenSession session(String tokenId, long expiresInSeconds) {
        return new RefreshTokenSession(
            tokenId, "user-1", "session-1", Instant.now().plusSeconds(expiresInSeconds), Instant.now(), null, null
        );
    }

    @Test
    void shouldSaveFindAndRevokeSession() {
        RefreshTokenSessionRepository repository = newRepository();
        RefreshTokenSession saved = session("token-1", 300);

        repository.save(saved);

        RefreshTokenSession found = repository.findByTokenId("token-1").orElseThrow();
        assertEquals("user-1", found.userId());
        assertEquals("session-1", found.sessionId());
        assertEquals(saved.expiresAt().getEpochSecond(), found.expiresAt().getEpochSecond());
        assertFalse(found.isRevoked());
        assertTrue(repository.findActiveByUserId("user-1").isPresent());

        repository.revoke("token-1", "logout");

        RefreshTokenSession revoked = repository.findByTokenId("token-1").orElseThrow();
        assertNotNull(revoked.revokedAt());
        assertEquals("logout", revoked.revokedReason());
        assertTrue(repository.findActiveByUserId("user-1").isEmpty());
    }

    @Test
    void unknownTokenAndUserShouldNotBeFound() {
        RefreshTokenSessionRepository repository = newRepository();

        assertTrue(repository.findByTokenId("missing").isEmpty());
        assertTrue(repository.findActiveByUserId("nobody").isEmpty());
        assertTrue(repository.findActiveBySessionId("missing-session").isEmpty());
    }

    @Test
    void shouldFindActiveSessionBySessionIdAndClearOnRevoke() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-1", 300));

        assertEquals("token-1", repository.findActiveBySessionId("session-1").orElseThrow().tokenId());

        repository.revoke("token-1", "logout");

        assertTrue(repository.findActiveBySessionId("session-1").isEmpty());
    }

    @Test
    void revokingAnUnknownTokenShouldChangeNothing() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-1", 300));

        repository.revoke("missing", "logout");

        assertEquals("token-1", repository.findActiveByUserId("user-1").orElseThrow().tokenId());
    }

    @Test
    void revokingANonActiveTokenShouldKeepTheActiveOne() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-old", 300));
        repository.save(session("token-new", 300));

        repository.revoke("token-old", "cleanup");

        assertTrue(repository.findByTokenId("token-old").orElseThrow().isRevoked());
        assertEquals("token-new", repository.findActiveByUserId("user-1").orElseThrow().tokenId());
    }

    @Test
    void revokeByUserIdShouldRevokeTheActiveSession() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-1", 300));

        repository.revokeByUserId("user-1", "admin");

        assertEquals("admin", repository.findByTokenId("token-1").orElseThrow().revokedReason());
        assertTrue(repository.findActiveByUserId("user-1").isEmpty());
        assertTrue(repository.findActiveBySessionId("session-1").isEmpty());
    }

    @Test
    void revokeByUserIdShouldNoOpWhenUserMissing() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-1", 300));

        repository.revokeByUserId("nobody", "admin");

        assertEquals("token-1", repository.findActiveByUserId("user-1").orElseThrow().tokenId());
        assertFalse(repository.findByTokenId("token-1").orElseThrow().isRevoked());
    }

    @Test
    void rotateIfActiveShouldRotateAndSwitchActiveToken() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-1", 300));

        boolean rotated = repository.rotateIfActive("user-1", "token-1", session("token-2", 600), "rotated");

        assertTrue(rotated);
        assertEquals("token-2", repository.findActiveByUserId("user-1").orElseThrow().tokenId());
        RefreshTokenSession previous = repository.findByTokenId("token-1").orElseThrow();
        assertTrue(previous.isRevoked());
        assertEquals("rotated", previous.revokedReason());
    }

    @Test
    void rotateIfActiveShouldFailWhenTokenIsNotActive() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-1", 300));
        repository.save(session("token-9", 300));

        boolean rotated = repository.rotateIfActive("user-1", "token-1", session("token-2", 600), "rotated");

        assertFalse(rotated);
        assertTrue(repository.findByTokenId("token-2").isEmpty());
    }

    @Test
    void rotateIfActiveShouldAllowSingleWinnerUnderConcurrency() throws Exception {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-1", 300));

        CountDownLatch latch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Boolean>> jobs = new ArrayList<>();
            for (String next : List.of("token-2", "token-3")) {
                jobs.add(() -> {
                    latch.await();
                    return repository.rotateIfActive("user-1", "token-1", session(next, 600), "rotated");
                });
            }

            List<Future<Boolean>> results = new ArrayList<>();
            for (Callable<Boolean> job : jobs) {
                results.add(executor.submit(job));
            }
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
    void anExpiredSessionShouldNotBeReportedAsActive() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(new RefreshTokenSession(
            "token-exp", "user-1", "session-1", Instant.now().minusSeconds(1), Instant.now().minusSeconds(120), null, null
        ));

        assertTrue(repository.findActiveByUserId("user-1").isEmpty());
    }

    @Test
    void concurrentSavesForTheSameUserShouldLeaveOneConsistentActiveSession() throws Exception {
        RefreshTokenSessionRepository repository = newRepository();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < CONCURRENT_REPETITIONS; i++) {
                String userId = "user-save-" + i;
                String tokenA = "a-" + i;
                String tokenB = "b-" + i;
                CyclicBarrier start = new CyclicBarrier(2);

                Future<?> first = executor.submit(() -> {
                    start.await();
                    repository.save(sessionOf(userId, tokenA));
                    return null;
                });
                Future<?> second = executor.submit(() -> {
                    start.await();
                    repository.save(sessionOf(userId, tokenB));
                    return null;
                });
                first.get();
                second.get();

                String active = repository.findActiveByUserId(userId).map(RefreshTokenSession::tokenId).orElse("none");
                assertTrue(
                    Set.of(tokenA, tokenB).contains(active),
                    "active must be one of the saved tokens in repetition " + i
                );
                assertTrue(repository.findByTokenId(tokenA).isPresent());
                assertTrue(repository.findByTokenId(tokenB).isPresent());
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void revokingTheReplacedSessionWhileTheNewOneIsSavedShouldKeepTheNewOne() throws Exception {
        RefreshTokenSessionRepository repository = newRepository();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < CONCURRENT_REPETITIONS; i++) {
                String userId = "user-" + i;
                String oldTokenId = "old-" + i;
                String newTokenId = "new-" + i;
                repository.save(sessionOf(userId, oldTokenId));
                CyclicBarrier start = new CyclicBarrier(2);

                Future<?> revocation = executor.submit(() -> {
                    start.await();
                    repository.revoke(oldTokenId, "single_session_replaced");
                    return null;
                });
                Future<?> login = executor.submit(() -> {
                    start.await();
                    repository.save(sessionOf(userId, newTokenId));
                    return null;
                });
                revocation.get();
                login.get();

                assertEquals(
                    newTokenId,
                    repository.findActiveByUserId(userId).map(RefreshTokenSession::tokenId).orElse("none"),
                    "the new session was lost in repetition " + i
                );
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private static RefreshTokenSession sessionOf(String userId, String tokenId) {
        return new RefreshTokenSession(
            tokenId, userId, "session-" + tokenId, Instant.now().plusSeconds(300), Instant.now(), null, null
        );
    }

    @Test
    void rotateIfActiveShouldFailForRevokedOrExpiredCurrentToken() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(new RefreshTokenSession(
            "token-exp", "user-1", "session-1", Instant.now().minusSeconds(1), Instant.now().minusSeconds(120), null, null
        ));

        assertFalse(repository.rotateIfActive("user-1", "token-exp", session("token-next", 600), "rotated"));

        repository.save(session("token-valid", 300));
        repository.revoke("token-valid", "logout");

        assertFalse(repository.rotateIfActive("user-1", "token-valid", session("token-next-2", 600), "rotated"));
    }

    @Test
    void revokeBySessionIdShouldRevokeActiveTokenAndClearIndexes() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-1", 300));

        repository.revokeBySessionId("session-1", "logout");

        RefreshTokenSession revoked = repository.findByTokenId("token-1").orElseThrow();
        assertNotNull(revoked.revokedAt());
        assertEquals("logout", revoked.revokedReason());
        assertTrue(repository.findActiveBySessionId("session-1").isEmpty());
        assertTrue(repository.findActiveByUserId("user-1").isEmpty());
    }

    @Test
    void revokeBySessionIdShouldNoOpWhenSessionMissing() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-1", 300));

        repository.revokeBySessionId("missing-session", "logout");

        assertEquals("token-1", repository.findActiveBySessionId("session-1").orElseThrow().tokenId());
        assertFalse(repository.findByTokenId("token-1").orElseThrow().isRevoked());
    }

    @Test
    void revokeBySessionIdConcurrentWithRotateShouldLeaveNoActiveReplacement() throws Exception {
        RefreshTokenSessionRepository repository = newRepository();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < CONCURRENT_REPETITIONS; i++) {
                final int repetition = i;
                String userId = "user-race-" + repetition;
                String sessionId = "session-race-" + repetition;
                String tokenA = "a-" + repetition;
                String tokenB = "b-" + repetition;
                repository.save(new RefreshTokenSession(
                    tokenA, userId, sessionId, Instant.now().plusSeconds(300), Instant.now(), null, null
                ));
                CyclicBarrier start = new CyclicBarrier(2);

                Future<Boolean> rotation = executor.submit(() -> {
                    start.await();
                    return repository.rotateIfActive(
                        userId,
                        tokenA,
                        new RefreshTokenSession(
                            tokenB, userId, sessionId, Instant.now().plusSeconds(600), Instant.now(), null, null
                        ),
                        "rotated"
                    );
                });
                Future<?> logout = executor.submit(() -> {
                    start.await();
                    repository.revokeBySessionId(sessionId, "logout");
                    return null;
                });
                rotation.get();
                logout.get();

                assertTrue(
                    repository.findActiveBySessionId(sessionId).isEmpty(),
                    "session stayed active after concurrent logout/refresh in repetition " + repetition
                );
                assertTrue(
                    repository.findActiveByUserId(userId).isEmpty(),
                    "user stayed active after concurrent logout/refresh in repetition " + repetition
                );
                repository.findByTokenId(tokenB).ifPresent(session ->
                    assertTrue(
                        session.isRevoked(),
                        "replacement token stayed valid after concurrent logout in repetition " + repetition
                    )
                );
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void rotateIfActiveShouldFailAfterRevokeBySessionId() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-1", 300));

        repository.revokeBySessionId("session-1", "logout");

        assertFalse(repository.rotateIfActive("user-1", "token-1", session("token-2", 600), "rotated"));
        assertTrue(repository.findByTokenId("token-2").isEmpty());
        assertTrue(repository.findActiveBySessionId("session-1").isEmpty());
    }

    @Test
    void revokeByUserIdConcurrentWithRotateShouldLeaveNoActiveReplacement() throws Exception {
        RefreshTokenSessionRepository repository = newRepository();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < CONCURRENT_REPETITIONS; i++) {
                final int repetition = i;
                String userId = "user-replace-" + repetition;
                String sessionId = "session-replace-" + repetition;
                String tokenA = "ra-" + repetition;
                String tokenB = "rb-" + repetition;
                repository.save(new RefreshTokenSession(
                    tokenA, userId, sessionId, Instant.now().plusSeconds(300), Instant.now(), null, null
                ));
                CyclicBarrier start = new CyclicBarrier(2);

                Future<Boolean> rotation = executor.submit(() -> {
                    start.await();
                    return repository.rotateIfActive(
                        userId,
                        tokenA,
                        new RefreshTokenSession(
                            tokenB, userId, sessionId, Instant.now().plusSeconds(600), Instant.now(), null, null
                        ),
                        "rotated"
                    );
                });
                Future<?> revoke = executor.submit(() -> {
                    start.await();
                    repository.revokeByUserId(userId, "single_session_replaced");
                    return null;
                });
                rotation.get();
                revoke.get();

                assertTrue(
                    repository.findActiveByUserId(userId).isEmpty(),
                    "user stayed active after concurrent revokeByUserId/refresh in repetition " + repetition
                );
                assertTrue(
                    repository.findActiveBySessionId(sessionId).isEmpty(),
                    "old session stayed active after concurrent revokeByUserId/refresh in repetition " + repetition
                );
                repository.findByTokenId(tokenB).ifPresent(session ->
                    assertTrue(
                        session.isRevoked(),
                        "replacement token stayed valid after concurrent revokeByUserId in repetition " + repetition
                    )
                );
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void rotateIfActiveShouldFailAfterRevokeByUserId() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-1", 300));

        repository.revokeByUserId("user-1", "single_session_replaced");

        assertFalse(repository.rotateIfActive("user-1", "token-1", session("token-2", 600), "rotated"));
        assertTrue(repository.findByTokenId("token-2").isEmpty());
        assertTrue(repository.findActiveByUserId("user-1").isEmpty());
    }

    @Test
    void singleSessionReplaceShouldClearOldSessionEvenWhenRotateRaces() throws Exception {
        RefreshTokenSessionRepository repository = newRepository();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < CONCURRENT_REPETITIONS; i++) {
                final int repetition = i;
                String userId = "user-login-" + repetition;
                String oldSessionId = "session-old-" + repetition;
                String newSessionId = "session-new-" + repetition;
                String tokenA = "la-" + repetition;
                String tokenB = "lb-" + repetition;
                String tokenC = "lc-" + repetition;
                repository.save(new RefreshTokenSession(
                    tokenA, userId, oldSessionId, Instant.now().plusSeconds(300), Instant.now(), null, null
                ));
                CyclicBarrier start = new CyclicBarrier(2);

                Future<?> rotation = executor.submit(() -> {
                    start.await();
                    repository.rotateIfActive(
                        userId,
                        tokenA,
                        new RefreshTokenSession(
                            tokenB, userId, oldSessionId, Instant.now().plusSeconds(600), Instant.now(), null, null
                        ),
                        "rotated"
                    );
                    return null;
                });
                Future<?> replace = executor.submit(() -> {
                    start.await();
                    repository.revokeByUserId(userId, "single_session_replaced");
                    return null;
                });
                rotation.get();
                replace.get();

                repository.save(new RefreshTokenSession(
                    tokenC, userId, newSessionId, Instant.now().plusSeconds(300), Instant.now(), null, null
                ));

                assertEquals(
                    tokenC,
                    repository.findActiveByUserId(userId).map(RefreshTokenSession::tokenId).orElse("none"),
                    "login replacement lost in repetition " + repetition
                );
                assertTrue(
                    repository.findActiveBySessionId(oldSessionId).isEmpty(),
                    "old browser cookie stayed valid after login replace in repetition " + repetition
                );
                assertEquals(
                    tokenC,
                    repository.findActiveBySessionId(newSessionId).map(RefreshTokenSession::tokenId).orElse("none"),
                    "new session not active in repetition " + repetition
                );
            }
        } finally {
            executor.shutdownNow();
        }
    }
}
