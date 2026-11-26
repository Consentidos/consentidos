package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptDecision;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptKey;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptState;
import com.veterinaria.consentidos.features.auth.domain.repository.LoginAttemptRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
@Profile("local")
public class InMemoryLoginAttemptRepositoryAdapter extends AbstractLoginAttemptRepositoryAdapter implements LoginAttemptRepository {

    private final ConcurrentMap<String, LoginAttemptState> attempts = new ConcurrentHashMap<>();

    /** What is known about a key until {@code expiresAt}: the window while counting, the lockout once blocked. */
    private record Counter(int attempts, Instant expiresAt, boolean blocked) {

        boolean isExpired(Instant now) {
            return !expiresAt.isAfter(now);
        }
    }

    private final ConcurrentMap<String, Counter> counters = new ConcurrentHashMap<>();

    // compute runs atomically per key: the decision comes from the resulting counter, so there is
    // no read followed by a separate write.
    @Override
    public LoginAttemptDecision acquire(LoginAttemptKey key, LoginAttemptPolicy policy) {
        Instant now = Instant.now();
        Counter counter = counters.compute(key.value(), (ignored, current) -> next(current, now, policy));
        return counter.blocked()
            ? new LoginAttemptDecision.Blocked(Duration.between(now, counter.expiresAt()))
            : new LoginAttemptDecision.Allowed();
    }

    private static Counter next(Counter stored, Instant now, LoginAttemptPolicy policy) {
        Counter current = stored == null || stored.isExpired(now) ? null : stored;
        if (current == null) {
            return new Counter(1, now.plus(policy.window()), false);
        }
        if (current.blocked()) {
            return current;
        }
        if (current.attempts() >= policy.maxAttempts()) {
            return new Counter(current.attempts(), now.plus(policy.lockout()), true);
        }
        return new Counter(current.attempts() + 1, current.expiresAt(), false);
    }

    @Override
    public void release(LoginAttemptKey key) {
        Instant now = Instant.now();
        counters.computeIfPresent(key.value(), (ignored, current) -> {
            if (current.isExpired(now)) {
                return null;
            }
            if (current.blocked()) {
                return current;
            }
            return current.attempts() <= 1 ? null : new Counter(current.attempts() - 1, current.expiresAt(), false);
        });
    }

    @Override
    public void clear(LoginAttemptKey key) {
        counters.remove(key.value());
    }

    @Override
    public Optional<LoginAttemptState> findByKey(String key) {
        LoginAttemptState state = attempts.get(key);
        if (state == null) {
            return Optional.empty();
        }

        if (state.isExpired(Instant.now())) {
            attempts.remove(key);
            return Optional.empty();
        }

        return Optional.of(state);
    }

    @Override
    public void registerFailure(
        String key,
        String userHint,
        String deviceId,
        String clientIp,
        String userAgent,
        LoginAttemptPolicy policy
    ) {
        AttemptIdentity identity = new AttemptIdentity(key, userHint, deviceId, clientIp, userAgent);
        Instant now = Instant.now();
        attempts.compute(key, (ignored, current) -> buildStateFromTransition(new AttemptTransitionInput(identity, policy, now, current)));
    }

    @Override
    public void clear(String key) {
        attempts.remove(key);
    }

}
