package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptDecision;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptKey;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.repository.LoginAttemptRepository;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Behavior every {@link LoginAttemptRepository} adapter must honor.
 */
abstract class LoginAttemptRepositoryContract {

    protected abstract LoginAttemptRepository newRepository();

    private static final LoginAttemptKey KEY = LoginAttemptKey.forAccount("sub-1");
    private static final LoginAttemptKey OTHER_KEY = LoginAttemptKey.forAccount("sub-2");

    private static LoginAttemptPolicy policy(int max, long windowMillis, long lockoutMillis) {
        return new LoginAttemptPolicy(max, Duration.ofMillis(windowMillis), Duration.ofMillis(lockoutMillis));
    }

    private static void assertAllowed(LoginAttemptDecision decision) {
        assertInstanceOf(LoginAttemptDecision.Allowed.class, decision);
    }

    private static Duration assertBlocked(LoginAttemptDecision decision) {
        return assertInstanceOf(LoginAttemptDecision.Blocked.class, decision).retryAfter();
    }

    private static void acquireAllowed(LoginAttemptRepository repository, LoginAttemptKey key, LoginAttemptPolicy policy, int times) {
        for (int i = 0; i < times; i++) {
            assertAllowed(repository.acquire(key, policy));
        }
    }

    private static void pause(Duration duration) {
        LockSupport.parkNanos(duration.toNanos());
    }

    @Test
    void theFirstMaxAcquiresShouldBeAllowedAndTheNextBlocked() {
        LoginAttemptRepository repository = newRepository();
        LoginAttemptPolicy policy = policy(3, 60_000, 900_000);

        acquireAllowed(repository, KEY, policy, 3);
        Duration retryAfter = assertBlocked(repository.acquire(KEY, policy));

        assertTrue(retryAfter.compareTo(Duration.ofMillis(899_000)) > 0);
        assertTrue(retryAfter.compareTo(Duration.ofMillis(900_000)) <= 0);
    }

    @Test
    void aBlockedAcquireShouldNeitherCountNorExtendTheBlock() throws Exception {
        LoginAttemptRepository repository = newRepository();
        LoginAttemptPolicy policy = policy(1, 60_000, 10_000);
        acquireAllowed(repository, KEY, policy, 1);
        Duration first = assertBlocked(repository.acquire(KEY, policy));

        pause(Duration.ofMillis(80));
        Duration second = assertBlocked(repository.acquire(KEY, policy));

        assertTrue(second.compareTo(first) < 0, "the block must keep shrinking, not restart");
    }

    @Test
    void releaseShouldGiveBackOneAttempt() {
        LoginAttemptRepository repository = newRepository();
        LoginAttemptPolicy policy = policy(3, 60_000, 900_000);
        acquireAllowed(repository, KEY, policy, 3);

        repository.release(KEY);

        assertAllowed(repository.acquire(KEY, policy));
        assertBlocked(repository.acquire(KEY, policy));
    }

    @Test
    void releaseShouldNeverCreditMoreThanWhatWasReserved() {
        LoginAttemptRepository repository = newRepository();
        LoginAttemptPolicy policy = policy(3, 60_000, 900_000);
        repository.release(KEY);
        acquireAllowed(repository, KEY, policy, 1);
        repository.release(KEY);
        repository.release(KEY);

        acquireAllowed(repository, KEY, policy, 3);

        assertBlocked(repository.acquire(KEY, policy));
    }

    @Test
    void releaseShouldNotLiftABlock() {
        LoginAttemptRepository repository = newRepository();
        LoginAttemptPolicy policy = policy(1, 60_000, 900_000);
        acquireAllowed(repository, KEY, policy, 1);
        assertBlocked(repository.acquire(KEY, policy));

        repository.release(KEY);

        assertBlocked(repository.acquire(KEY, policy));
    }

    @Test
    void clearShouldLiftABlock() {
        LoginAttemptRepository repository = newRepository();
        LoginAttemptPolicy policy = policy(1, 60_000, 900_000);
        acquireAllowed(repository, KEY, policy, 1);
        assertBlocked(repository.acquire(KEY, policy));

        repository.clear(KEY);

        assertAllowed(repository.acquire(KEY, policy));
    }

    @Test
    void theCountShouldStartOverWhenTheWindowEnds() throws Exception {
        LoginAttemptRepository repository = newRepository();
        LoginAttemptPolicy policy = policy(2, 200, 10_000);
        acquireAllowed(repository, KEY, policy, 2);

        pause(Duration.ofMillis(350));

        acquireAllowed(repository, KEY, policy, 2);
        assertBlocked(repository.acquire(KEY, policy));
    }

    @Test
    void aBlockShouldEndWhenTheLockoutEnds() throws Exception {
        LoginAttemptRepository repository = newRepository();
        LoginAttemptPolicy policy = policy(1, 60_000, 200);
        acquireAllowed(repository, KEY, policy, 1);
        assertBlocked(repository.acquire(KEY, policy));

        pause(Duration.ofMillis(350));

        assertAllowed(repository.acquire(KEY, policy));
    }

    @Test
    void keysShouldBeCountedIndependently() {
        LoginAttemptRepository repository = newRepository();
        LoginAttemptPolicy policy = policy(1, 60_000, 900_000);
        acquireAllowed(repository, KEY, policy, 1);
        assertBlocked(repository.acquire(KEY, policy));

        assertAllowed(repository.acquire(OTHER_KEY, policy));
        assertAllowed(repository.acquire(LoginAttemptKey.forAddress("203.0.113.7"), policy));
    }

    // Guard for the stale-state race: an expired state used to be deleted by a separate step that
    // could erase a failure counted in between. These pass on arrival (nothing deletes stale
    // state any more); they keep that defect from coming back.
    @Test
    void attemptsCountedRightAfterAStateExpiresShouldNeverBeLost() throws Exception {
        LoginAttemptRepository repository = newRepository();
        // Use a TTL Redis can reliably expire, then wait past it with margin (3ms+6ms was flaky).
        LoginAttemptPolicy shortLived = policy(5, 100, 900_000);
        LoginAttemptPolicy normal = policy(2, 60_000, 900_000);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int repetition = 0; repetition < 100; repetition++) {
                LoginAttemptKey key = LoginAttemptKey.forAccount("expiry-" + repetition);
                assertAllowed(repository.acquire(key, shortLived));
                pause(Duration.ofMillis(250));

                CyclicBarrier barrier = new CyclicBarrier(2);
                List<Future<LoginAttemptDecision>> results = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    results.add(executor.submit(() -> {
                        barrier.await();
                        return repository.acquire(key, normal);
                    }));
                }
                for (Future<LoginAttemptDecision> result : results) {
                    assertAllowed(result.get());
                }

                assertBlocked(repository.acquire(key, normal));
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void aBurstOfFourTimesTheLimitShouldAllowExactlyTheLimitAndNeverFail() throws Exception {
        int max = 3;
        LoginAttemptRepository repository = newRepository();
        LoginAttemptPolicy policy = policy(max, 60_000, 900_000);
        ExecutorService executor = Executors.newFixedThreadPool(4 * max);
        try {
            for (int repetition = 0; repetition < 20; repetition++) {
                LoginAttemptKey key = LoginAttemptKey.forAccount("burst-" + repetition);
                CountDownLatch start = new CountDownLatch(1);
                List<Future<LoginAttemptDecision>> results = new ArrayList<>();
                for (int i = 0; i < 4 * max; i++) {
                    results.add(executor.submit(() -> {
                        start.await();
                        return repository.acquire(key, policy);
                    }));
                }
                start.countDown();

                int allowed = 0;
                for (Future<LoginAttemptDecision> result : results) {
                    if (result.get() instanceof LoginAttemptDecision.Allowed) {
                        allowed++;
                    }
                }
                assertEquals(max, allowed, "repetition " + repetition);
            }
        } finally {
            executor.shutdownNow();
        }
    }
}
