package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptState;
import com.veterinaria.consentidos.features.auth.domain.repository.LoginAttemptRepository;
import com.veterinaria.consentidos.features.auth.infrastructure.config.RedisAuthProperties;
import io.lettuce.core.RedisClient;
import io.lettuce.core.TransactionResult;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

@Component
@Profile("!local | external-storage")
public class RedisLoginAttemptRepositoryAdapter extends AbstractLoginAttemptRepositoryAdapter implements LoginAttemptRepository {

    private static final String PREFIX = "login:attempt:";

    private final RedisClient redisClient;
    private final StatefulRedisConnection<String, String> connection;
    private final RedisAuthProperties properties;

    public RedisLoginAttemptRepositoryAdapter(
        RedisClient redisClient,
        StatefulRedisConnection<String, String> connection,
        RedisAuthProperties properties
    ) {
        this.redisClient = redisClient;
        this.connection = connection;
        this.properties = properties;
    }

    @Override
    public Optional<LoginAttemptState> findByKey(String key) {
        RedisCommands<String, String> commands = connection.sync();
        Map<String, String> values = commands.hgetall(redisKey(key));
        if (values == null || values.isEmpty()) {
            return Optional.empty();
        }

        LoginAttemptState state = fromHash(key, values);
        if (state.isExpired(Instant.now())) {
            commands.del(redisKey(key));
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
        String storageKey = redisKey(key);

        try (StatefulRedisConnection<String, String> txConnection = redisClient.connect()) {
            RedisCommands<String, String> txCommands = txConnection.sync();
            for (int attempt = 0; attempt < 5; attempt++) {
                if (tryRegisterFailure(txCommands, storageKey, key, userHint, deviceId, clientIp, userAgent, policy)) {
                    return;
                }
            }
        }

        throw new IllegalStateException("Unable to register login failure due to concurrent updates");
    }

    private boolean tryRegisterFailure(
        RedisCommands<String, String> commands,
        String storageKey,
        String key,
        String userHint,
        String deviceId,
        String clientIp,
        String userAgent,
        LoginAttemptPolicy policy
    ) {
        commands.watch(storageKey);
        Instant now = Instant.now();
        LoginAttemptState current = loadCurrentState(commands, storageKey, key, now).orElse(null);
        LoginAttemptState nextState = buildNextState(key, userHint, deviceId, clientIp, userAgent, policy, now, current);

        commands.multi();
        commands.hset(storageKey, toStorageMap(nextState));
        commands.expire(storageKey, ttlSeconds(nextState.expiresAt()));
        TransactionResult txResult = commands.exec();
        return txResult != null;
    }

    private Optional<LoginAttemptState> loadCurrentState(
        RedisCommands<String, String> commands,
        String storageKey,
        String key,
        Instant now
    ) {
        Map<String, String> values = commands.hgetall(storageKey);
        if (values == null || values.isEmpty()) {
            return Optional.empty();
        }

        LoginAttemptState existing = fromHash(key, values);
        if (existing.isExpired(now)) {
            return Optional.empty();
        }
        return Optional.of(existing);
    }

    private LoginAttemptState buildNextState(
        String key,
        String userHint,
        String deviceId,
        String clientIp,
        String userAgent,
        LoginAttemptPolicy policy,
        Instant now,
        LoginAttemptState current
    ) {
        Instant windowStartedAt = current == null ? now : current.windowStartedAt();
        int attempts = current == null ? 1 : current.attempts() + 1;
        Instant blockedUntil = attempts >= policy.maxAttempts() ? now.plus(policy.lockout()) : null;
        Instant expiresAt = blockedUntil != null ? blockedUntil : windowStartedAt.plus(policy.window());

        return buildState(new LoginAttemptBuildInput(
            key,
            userHint,
            deviceId,
            clientIp,
            userAgent,
            attempts,
            windowStartedAt,
            now,
            blockedUntil,
            expiresAt
        ));
    }

    @Override
    public void clear(String key) {
        connection.sync().del(redisKey(key));
    }

    private LoginAttemptState fromHash(String key, Map<String, String> values) {
        return new LoginAttemptState(
            key,
            blankToNull(values.get("userHint")),
            blankToNull(values.get("deviceId")),
            blankToNull(values.get("ipHash")),
            blankToNull(values.get("userAgentHash")),
            Integer.parseInt(values.getOrDefault("attempts", "0")),
            Instant.parse(values.get("windowStartedAt")),
            Instant.parse(values.get("lastAttemptAt")),
            parseInstant(values.get("blockedUntil")),
            Instant.parse(values.get("expiresAt"))
        );
    }

    private String redisKey(String key) {
        return properties.getKeyPrefix() + ":" + PREFIX + key;
    }

    private long ttlSeconds(Instant expiresAt) {
        long seconds = Duration.between(Instant.now(), expiresAt).getSeconds();
        return Math.max(1L, seconds);
    }

}

