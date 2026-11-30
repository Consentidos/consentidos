package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptDecision;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptKey;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.repository.LoginAttemptRepository;
import com.veterinaria.consentidos.features.auth.infrastructure.config.RedisAuthProperties;
import io.lettuce.core.ScriptOutputType;
import io.lettuce.core.api.StatefulRedisConnection;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@Profile("!local")
public class RedisLoginAttemptRepositoryAdapter implements LoginAttemptRepository {

    private static final String PREFIX = "login:attempt:";

    // Redis runs a script without interleaving other commands, so each of these is one indivisible
    // step. Time is Redis' own TTL: the window while counting, the lockout once blocked. An
    // expired key simply disappears, so nothing ever has to delete a stale state by hand.
    //
    // ACQUIRE returns 0 when the attempt is allowed, or the milliseconds left of the block.
    // ARGV: max attempts, window ms, lockout ms.
    private static final String ACQUIRE_SCRIPT = """
        if redis.call('HEXISTS', KEYS[1], 'blocked') == 1 then
          return math.max(1, redis.call('PTTL', KEYS[1]))
        end
        local attempts = tonumber(redis.call('HGET', KEYS[1], 'attempts')) or 0
        if attempts >= tonumber(ARGV[1]) then
          redis.call('HSET', KEYS[1], 'blocked', '1')
          redis.call('PEXPIRE', KEYS[1], ARGV[3])
          return tonumber(ARGV[3])
        end
        redis.call('HINCRBY', KEYS[1], 'attempts', 1)
        if attempts == 0 then
          redis.call('PEXPIRE', KEYS[1], ARGV[2])
        end
        return 0
        """;

    private static final String RELEASE_SCRIPT = """
        if redis.call('HEXISTS', KEYS[1], 'blocked') == 1 then
          return 0
        end
        local attempts = tonumber(redis.call('HGET', KEYS[1], 'attempts')) or 0
        if attempts <= 1 then
          redis.call('DEL', KEYS[1])
        else
          redis.call('HINCRBY', KEYS[1], 'attempts', -1)
        end
        return 0
        """;

    private final StatefulRedisConnection<String, String> connection;
    private final RedisAuthProperties properties;

    public RedisLoginAttemptRepositoryAdapter(
        StatefulRedisConnection<String, String> connection,
        RedisAuthProperties properties
    ) {
        this.connection = connection;
        this.properties = properties;
    }

    @Override
    public LoginAttemptDecision acquire(LoginAttemptKey key, LoginAttemptPolicy policy) {
        Long retryAfterMillis = connection.sync().eval(
            ACQUIRE_SCRIPT,
            ScriptOutputType.INTEGER,
            new String[] {redisKey(key)},
            Integer.toString(policy.maxAttempts()),
            Long.toString(policy.window().toMillis()),
            Long.toString(policy.lockout().toMillis())
        );
        return retryAfterMillis == 0
            ? new LoginAttemptDecision.Allowed()
            : new LoginAttemptDecision.Blocked(Duration.ofMillis(retryAfterMillis));
    }

    @Override
    public void release(LoginAttemptKey key) {
        connection.sync().eval(RELEASE_SCRIPT, ScriptOutputType.INTEGER, new String[] {redisKey(key)});
    }

    @Override
    public void clear(LoginAttemptKey key) {
        connection.sync().del(redisKey(key));
    }

    private String redisKey(LoginAttemptKey key) {
        return properties.getKeyPrefix() + ":" + PREFIX + key.value();
    }
}
