package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptState;
import com.veterinaria.consentidos.features.auth.domain.repository.LoginAttemptRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
@Profile("local & !external-storage")
public class InMemoryLoginAttemptRepositoryAdapter extends AbstractLoginAttemptRepositoryAdapter implements LoginAttemptRepository {

    private final ConcurrentMap<String, LoginAttemptState> attempts = new ConcurrentHashMap<>();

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
