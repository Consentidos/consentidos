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

    private record RedisAttemptContext(
        String storageKey,
        AttemptIdentity identity,
        LoginAttemptPolicy policy
    ) {
    }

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
        RedisAttemptContext context = new RedisAttemptContext(
            redisKey(key),
            new AttemptIdentity(key, userHint, deviceId, clientIp, userAgent),
            policy
        );

        try (StatefulRedisConnection<String, String> txConnection = redisClient.connect()) {
            RedisCommands<String, String> txCommands = txConnection.sync();
            for (int attempt = 0; attempt < 5; attempt++) {
                if (tryRegisterFailure(txCommands, context)) {
                    return;
                }
            }
        }

        throw new IllegalStateException("Unable to register login failure due to concurrent updates");
    }

    private boolean tryRegisterFailure(
        RedisCommands<String, String> commands,
        RedisAttemptContext context
    ) {
        commands.watch(context.storageKey());
        Instant now = Instant.now();
        LoginAttemptState current = loadCurrentState(commands, context, now).orElse(null);
        LoginAttemptState nextState = buildStateFromTransition(new AttemptTransitionInput(context.identity(), context.policy(), now, current));

        commands.multi();
        commands.hset(context.storageKey(), toStorageMap(nextState));
        commands.expire(context.storageKey(), ttlSeconds(nextState.expiresAt()));
        TransactionResult txResult = commands.exec();
        return !txResult.wasDiscarded();
    }

    private Optional<LoginAttemptState> loadCurrentState(
        RedisCommands<String, String> commands,
        RedisAttemptContext context,
        Instant now
    ) {
        Map<String, String> values = commands.hgetall(context.storageKey());
        if (values == null || values.isEmpty()) {
            return Optional.empty();
        }

        LoginAttemptState existing = fromHash(context.identity().key(), values);
        if (existing.isExpired(now)) {
            return Optional.empty();
        }
        return Optional.of(existing);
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

