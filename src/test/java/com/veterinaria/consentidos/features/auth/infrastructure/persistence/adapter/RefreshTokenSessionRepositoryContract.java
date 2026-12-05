package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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

        repository.revokeBySessionId("session-1", "logout");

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

        repository.revokeBySessionId("session-1", "logout");

        assertTrue(repository.findActiveBySessionId("session-1").isEmpty());
    }

    @Test
    void saveShouldRevokeThePreviousActiveSessionForTheSameUser() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-old", 300));
        repository.save(session("token-new", 300));

        assertTrue(repository.findByTokenId("token-old").orElseThrow().isRevoked());
        assertEquals("single_session_replaced", repository.findByTokenId("token-old").orElseThrow().revokedReason());
        assertEquals("token-new", repository.findActiveByUserId("user-1").orElseThrow().tokenId());
        assertEquals("token-new", repository.findActiveBySessionId("session-1").orElseThrow().tokenId());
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

        Optional<Instant> rotated = repository.rotateIfActive("user-1", "token-1", session("token-2", 600), "rotated");

        assertTrue(rotated.isPresent());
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

        Optional<Instant> rotated = repository.rotateIfActive("user-1", "token-1", session("token-2", 600), "rotated");

        assertTrue(rotated.isEmpty());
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
                    return repository.rotateIfActive("user-1", "token-1", session(next, 600), "rotated").isPresent();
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
    void concurrentSavesForTheSameUserShouldLeaveOnlyOneCookieAbleToAuthenticate() throws Exception {
        RefreshTokenSessionRepository repository = newRepository();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < CONCURRENT_REPETITIONS; i++) {
                String userId = "user-save-" + i;
                String tokenA = "a-" + i;
                String tokenB = "b-" + i;
                String sessionA = "session-" + tokenA;
                String sessionB = "session-" + tokenB;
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

                String activeToken = repository.findActiveByUserId(userId).map(RefreshTokenSession::tokenId).orElse("none");
                assertTrue(
                    Set.of(tokenA, tokenB).contains(activeToken),
                    "active must be one of the saved tokens in repetition " + i
                );

                boolean sessionAActive = repository.findActiveBySessionId(sessionA).isPresent();
                boolean sessionBActive = repository.findActiveBySessionId(sessionB).isPresent();
                assertEquals(
                    1,
                    (sessionAActive ? 1 : 0) + (sessionBActive ? 1 : 0),
                    "exactly one cookie may authenticate after concurrent logins in repetition " + i
                );
                if (tokenA.equals(activeToken)) {
                    assertTrue(sessionAActive);
                    assertFalse(sessionBActive);
                    assertTrue(repository.findByTokenId(tokenB).orElseThrow().isRevoked());
                } else {
                    assertTrue(sessionBActive);
                    assertFalse(sessionAActive);
                    assertTrue(repository.findByTokenId(tokenA).orElseThrow().isRevoked());
                }
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void replacedSessionCookieMustNotAuthenticateEvenIfHashRemains() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(sessionOf("user-1", "token-a"));
        repository.save(sessionOf("user-1", "token-b"));

        assertTrue(repository.findActiveBySessionId("session-token-a").isEmpty());
        assertEquals("token-b", repository.findActiveBySessionId("session-token-b").orElseThrow().tokenId());
        assertEquals("single_session_replaced", repository.findByTokenId("token-a").orElseThrow().revokedReason());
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

                String oldSessionId = "session-" + oldTokenId;
                Future<?> revocation = executor.submit(() -> {
                    start.await();
                    repository.revokeBySessionId(oldSessionId, "single_session_replaced");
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

        assertTrue(repository.rotateIfActive("user-1", "token-exp", session("token-next", 600), "rotated").isEmpty());

        repository.save(session("token-valid", 300));
        repository.revokeBySessionId("session-1", "logout");

        assertTrue(repository.rotateIfActive("user-1", "token-valid", session("token-next-2", 600), "rotated").isEmpty());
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
                    ).isPresent();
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

        assertTrue(repository.rotateIfActive("user-1", "token-1", session("token-2", 600), "rotated").isEmpty());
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
                    ).isPresent();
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

        assertTrue(repository.rotateIfActive("user-1", "token-1", session("token-2", 600), "rotated").isEmpty());
        assertTrue(repository.findByTokenId("token-2").isEmpty());
        assertTrue(repository.findActiveByUserId("user-1").isEmpty());
    }

    @Test
    void singleSessionReplaceShouldClearOldSessionEvenWhenRotateRaces() throws Exception {
        RefreshTokenSessionRepository repository = newRepository();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < CONCURRENT_REPETITIONS; i++) {
                String userId = "user-login-" + i;
                String oldSessionId = "session-old-" + i;
                String newSessionId = "session-new-" + i;
                String tokenA = "la-" + i;
                String tokenB = "lb-" + i;
                String tokenC = "lc-" + i;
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
                    "login replacement lost in repetition " + i
                );
                assertTrue(
                    repository.findActiveBySessionId(oldSessionId).isEmpty(),
                    "old browser cookie stayed valid after login replace in repetition " + i
                );
                assertEquals(
                    tokenC,
                    repository.findActiveBySessionId(newSessionId).map(RefreshTokenSession::tokenId).orElse("none"),
                    "new session not active in repetition " + i
                );
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void findActiveLookupsShouldNotSpuriouslyMissDuringConcurrentRotate() throws Exception {
        RefreshTokenSessionRepository repository = newRepository();
        ExecutorService executor = Executors.newFixedThreadPool(3);
        try {
            for (int i = 0; i < CONCURRENT_REPETITIONS; i++) {
                String userId = "user-lookup-" + i;
                String sessionId = "session-lookup-" + i;
                String tokenA = "la-" + i;
                String tokenB = "lb-" + i;
                repository.save(new RefreshTokenSession(
                    tokenA, userId, sessionId, Instant.now().plusSeconds(300), Instant.now(), null, null
                ));
                CyclicBarrier start = new CyclicBarrier(3);

                Future<Boolean> rotation = executor.submit(() -> {
                    start.await();
                    return repository.rotateIfActive(
                        userId,
                        tokenA,
                        new RefreshTokenSession(
                            tokenB, userId, sessionId, Instant.now().plusSeconds(600), Instant.now(), null, null
                        ),
                        "rotated"
                    ).isPresent();
                });
                Future<Optional<RefreshTokenSession>> byUser = executor.submit(() -> {
                    start.await();
                    return repository.findActiveByUserId(userId);
                });
                Future<Optional<RefreshTokenSession>> bySession = executor.submit(() -> {
                    start.await();
                    return repository.findActiveBySessionId(sessionId);
                });

                boolean rotated = rotation.get();
                Optional<RefreshTokenSession> foundByUser = byUser.get();
                Optional<RefreshTokenSession> foundBySession = bySession.get();

                assertTrue(rotated, "rotate should succeed in repetition " + i);
                assertTrue(
                    repository.findActiveByUserId(userId).isPresent()
                        && repository.findActiveBySessionId(sessionId).isPresent(),
                    "session must remain active after rotate in repetition " + i
                );
                assertTrue(
                    foundByUser.isPresent(),
                    "findActiveByUserId spuriously missed during rotate in repetition " + i
                );
                assertTrue(
                    foundBySession.isPresent(),
                    "findActiveBySessionId spuriously missed during rotate in repetition " + i
                );
                assertTrue(Set.of(tokenA, tokenB).contains(foundByUser.orElseThrow().tokenId()));
                assertTrue(Set.of(tokenA, tokenB).contains(foundBySession.orElseThrow().tokenId()));
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void rotateBySessionIdShouldRotateWhateverTokenCurrentlyOwnsTheSession() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-1", 300));
        assertTrue(repository.rotateIfActive("user-1", "token-1", session("token-2", 600), "rotated").isPresent());

        Optional<Instant> rotated = repository.rotateBySessionId(
            "session-1",
            session("token-3", 900),
            "rotated"
        );

        assertTrue(rotated.isPresent());
        assertEquals("token-3", repository.findActiveBySessionId("session-1").orElseThrow().tokenId());
        assertTrue(repository.findByTokenId("token-2").orElseThrow().isRevoked());
    }

    @Test
    void rotateShouldRejectExpiredReplacementAndKeepCurrentExpiryMonotonic() {
        RefreshTokenSessionRepository repository = newRepository();
        Instant longerExpiry = Instant.now().plusSeconds(600);
        Instant issuedAt = Instant.now().minusSeconds(30);
        repository.save(new RefreshTokenSession(
            "token-1", "user-1", "session-1", longerExpiry, issuedAt, null, null
        ));

        assertTrue(repository.rotateIfActive(
            "user-1",
            "token-1",
            new RefreshTokenSession(
                "token-expired-next", "user-1", "session-1",
                Instant.now().minusSeconds(1), issuedAt, null, null
            ),
            "rotated"
        ).isEmpty());
        assertEquals("token-1", repository.findActiveBySessionId("session-1").orElseThrow().tokenId());

        Instant shorterExpiry = longerExpiry.minusSeconds(120);
        Optional<Instant> committed = repository.rotateBySessionId(
            "session-1",
            new RefreshTokenSession(
                "token-2", "user-1", "session-1", shorterExpiry, issuedAt, null, null
            ),
            "rotated"
        );

        assertEquals(longerExpiry, committed.orElseThrow());
        RefreshTokenSession active = repository.findActiveBySessionId("session-1").orElseThrow();
        assertEquals("token-2", active.tokenId());
        assertEquals(longerExpiry, active.expiresAt());
    }

    @Test
    void rotateBySessionIdShouldFailWhenSessionMissingOrMismatched() {
        RefreshTokenSessionRepository repository = newRepository();
        repository.save(session("token-1", 300));

        assertTrue(repository.rotateBySessionId("missing", session("token-x", 600), "rotated").isEmpty());
        assertTrue(repository.rotateBySessionId(
            "session-1",
            new RefreshTokenSession(
                "token-x", "user-1", "other-session", Instant.now().plusSeconds(600), Instant.now(), null, null
            ),
            "rotated"
        ).isEmpty());
        assertEquals("token-1", repository.findActiveBySessionId("session-1").orElseThrow().tokenId());
    }

    @Test
    void rotateBySessionIdShouldSucceedAfterConcurrentRotateAdvancedTheToken() throws Exception {
        RefreshTokenSessionRepository repository = newRepository();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < CONCURRENT_REPETITIONS; i++) {
                String userId = "user-bysession-" + i;
                String sessionId = "session-bysession-" + i;
                String tokenA = "ba-" + i;
                String tokenB = "bb-" + i;
                String tokenC = "bc-" + i;
                repository.save(new RefreshTokenSession(
                    tokenA, userId, sessionId, Instant.now().plusSeconds(300), Instant.now(), null, null
                ));
                CyclicBarrier start = new CyclicBarrier(2);

                Future<Boolean> first = executor.submit(() -> {
                    start.await();
                    return repository.rotateBySessionId(
                        sessionId,
                        new RefreshTokenSession(
                            tokenB, userId, sessionId, Instant.now().plusSeconds(600), Instant.now(), null, null
                        ),
                        "rotated"
                    ).isPresent();
                });
                Future<Boolean> second = executor.submit(() -> {
                    start.await();
                    return repository.rotateBySessionId(
                        sessionId,
                        new RefreshTokenSession(
                            tokenC, userId, sessionId, Instant.now().plusSeconds(600), Instant.now(), null, null
                        ),
                        "rotated"
                    ).isPresent();
                });

                boolean firstWon = first.get();
                boolean secondWon = second.get();
                assertTrue(firstWon || secondWon, "at least one rotateBySessionId must succeed in repetition " + i);
                // With resolve-current-then-rotate (+ retry), both may succeed serially; one active remains.
                String active = repository.findActiveBySessionId(sessionId).map(RefreshTokenSession::tokenId).orElse("none");
                assertTrue(
                    Set.of(tokenB, tokenC).contains(active),
                    "active must be a rotated token in repetition " + i
                );
                assertEquals(
                    active,
                    repository.findActiveByUserId(userId).map(RefreshTokenSession::tokenId).orElse("none")
                );
            }
        } finally {
            executor.shutdownNow();
        }
    }
}
