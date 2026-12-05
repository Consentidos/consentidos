package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import com.veterinaria.consentidos.features.auth.infrastructure.config.RedisAuthProperties;
import io.lettuce.core.RedisClient;
import io.lettuce.core.ScriptOutputType;
import io.lettuce.core.TransactionResult;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class RedisRefreshTokenSessionRepositoryAdapter implements RefreshTokenSessionRepository {

	private static final String SESSION_PREFIX = "refresh:session:";
	private static final String ACTIVE_USER_PREFIX = "refresh:active-user:";
	private static final String BY_SESSION_PREFIX = "refresh:by-session:";
	private static final String REPLACE_REASON = "single_session_replaced";

	/**
	 * Replaces any previous active session for the user, then writes the new hash and indexes.
	 * KEYS[1]=session, KEYS[2]=active-user, KEYS[3]=by-session, KEYS[4]=key-prefix;
	 * ARGV[1]=ttlSeconds, ARGV[2]=tokenId, ARGV[3]=revokedAt, ARGV[4]=replaceReason, ARGV[5.]=hash pairs.
	 */
	private static final String SAVE_SCRIPT = """
        local previous = redis.call('GET', KEYS[2])
        if previous and previous ~= false and previous ~= '' and previous ~= ARGV[2] then
            local prevSessionKey = KEYS[4] .. ':refresh:session:' .. previous
            local prevSessionId = redis.call('HGET', prevSessionKey, 'sessionId')
            if prevSessionId and prevSessionId ~= false then
                redis.call('HSET', prevSessionKey, 'revokedAt', ARGV[3], 'revokedReason', ARGV[4])
                local prevBySession = KEYS[4] .. ':refresh:by-session:' .. prevSessionId
                if redis.call('GET', prevBySession) == previous then
                    redis.call('DEL', prevBySession)
                end
            end
        end
        redis.call('HSET', KEYS[1], unpack(ARGV, 5))
        redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
        redis.call('SET', KEYS[2], ARGV[2], 'EX', tonumber(ARGV[1]))
        redis.call('SET', KEYS[3], ARGV[2], 'EX', tonumber(ARGV[1]))
        return 1
        """;

	/**
	 * Resolves cookie sessionId only when the token is still the user's active-user pointer.
	 * Stale by-session indexes are deleted. Returns the session hash flat pairs, or empty.
	 * Expiry is not compared here: {@code Instant.toString()} has variable fractional precision,
	 * so lexical {@code <} is unsafe; Java filters with {@link Instant} after parse.
	 * KEYS[1]=by-session, KEYS[2]=key-prefix.
	 */
	private static final String FIND_ACTIVE_BY_SESSION_SCRIPT = """
        local tokenId = redis.call('GET', KEYS[1])
        if (not tokenId) or (tokenId == false) or (tokenId == '') then
            return {}
        end
        local sessionKey = KEYS[2] .. ':refresh:session:' .. tokenId
        local userId = redis.call('HGET', sessionKey, 'userId')
        if (not userId) or (userId == false) then
            redis.call('DEL', KEYS[1])
            return {}
        end
        local activeKey = KEYS[2] .. ':refresh:active-user:' .. userId
        if redis.call('GET', activeKey) ~= tokenId then
            redis.call('DEL', KEYS[1])
            return {}
        end
        local revokedAt = redis.call('HGET', sessionKey, 'revokedAt')
        if revokedAt and revokedAt ~= false and revokedAt ~= '' then
            return {}
        end
        local expiresAt = redis.call('HGET', sessionKey, 'expiresAt')
        if (not expiresAt) or (expiresAt == false) or (expiresAt == '') then
            return {}
        end
        return redis.call('HGETALL', sessionKey)
        """;

	/**
	 * Resolves active-user → session hash in one step so a concurrent rotate cannot make the
	 * lookup observe a revoked predecessor and report empty while a replacement is active.
	 * Expiry is filtered in Java after parse (see find-by-session script).
	 * KEYS[1]=active-user, KEYS[2]=key-prefix.
	 */
	private static final String FIND_ACTIVE_BY_USER_SCRIPT = """
        local tokenId = redis.call('GET', KEYS[1])
        if (not tokenId) or (tokenId == false) or (tokenId == '') then
            return {}
        end
        local sessionKey = KEYS[2] .. ':refresh:session:' .. tokenId
        local revokedAt = redis.call('HGET', sessionKey, 'revokedAt')
        if revokedAt and revokedAt ~= false and revokedAt ~= '' then
            return {}
        end
        local expiresAt = redis.call('HGET', sessionKey, 'expiresAt')
        if (not expiresAt) or (expiresAt == false) or (expiresAt == '') then
            return {}
        end
        return redis.call('HGETALL', sessionKey)
        """;

	/**
	 * Resolves sessionId → current tokenId and revokes that token in one step so a concurrent
	 * rotate cannot leave a replacement indexed as active.
	 * KEYS[1]=by-session, KEYS[2]=key-prefix (builds session/active-user keys);
	 * ARGV[1]=revokedAt ISO-8601, ARGV[2]=reason.
	 * Returns 1 if a token was revoked, 0 if the session index was missing.
	 * HSET keeps the existing hash TTL.
	 */
	private static final String REVOKE_BY_SESSION_SCRIPT = """
        local tokenId = redis.call('GET', KEYS[1])
        if (not tokenId) or (tokenId == false) or (tokenId == '') then
            return 0
        end
        local sessionKey = KEYS[2] .. ':refresh:session:' .. tokenId
        local userId = redis.call('HGET', sessionKey, 'userId')
        if (not userId) or (userId == false) then
            redis.call('DEL', KEYS[1])
            return 0
        end
        redis.call('HSET', sessionKey, 'revokedAt', ARGV[1], 'revokedReason', ARGV[2])
        redis.call('DEL', KEYS[1])
        local activeKey = KEYS[2] .. ':refresh:active-user:' .. userId
        if redis.call('GET', activeKey) == tokenId then
            redis.call('DEL', activeKey)
        end
        return 1
        """;

	/**
	 * Resolves userId → current tokenId and revokes that token in one step so a concurrent
	 * rotate cannot leave a replacement indexed as active (login single-session replace).
	 * KEYS[1]=active-user, KEYS[2]=key-prefix (builds session/by-session keys);
	 * ARGV[1]=revokedAt ISO-8601, ARGV[2]=reason.
	 * Returns 1 if a token was revoked, 0 if the active-user index was missing.
	 */
	private static final String REVOKE_BY_USER_SCRIPT = """
        local tokenId = redis.call('GET', KEYS[1])
        if (not tokenId) or (tokenId == false) or (tokenId == '') then
            return 0
        end
        local sessionKey = KEYS[2] .. ':refresh:session:' .. tokenId
        local sessionId = redis.call('HGET', sessionKey, 'sessionId')
        if (not sessionId) or (sessionId == false) then
            redis.call('DEL', KEYS[1])
            return 0
        end
        redis.call('HSET', sessionKey, 'revokedAt', ARGV[1], 'revokedReason', ARGV[2])
        redis.call('DEL', KEYS[1])
        local bySessionKey = KEYS[2] .. ':refresh:by-session:' .. sessionId
        if redis.call('GET', bySessionKey) == tokenId then
            redis.call('DEL', bySessionKey)
        end
        return 1
        """;

	private final RedisClient redisClient;
	private final StatefulRedisConnection<String, String> connection;
	private final RedisAuthProperties properties;

	public RedisRefreshTokenSessionRepositoryAdapter(
		RedisClient redisClient,
		StatefulRedisConnection<String, String> connection,
		RedisAuthProperties properties
	) {
		this.redisClient = redisClient;
		this.connection = connection;
		this.properties = properties;
	}

	@Override
	public void save(RefreshTokenSession session) {
		Map<String, String> hash = toHash(session);
		String[] args = new String[4 + hash.size() * 2];
		args[0] = Long.toString(ttlSeconds(session.expiresAt()));
		args[1] = session.tokenId();
		args[2] = Instant.now().toString();
		args[3] = REPLACE_REASON;
		int index = 4;
		for (Map.Entry<String, String> entry : hash.entrySet()) {
			args[index++] = entry.getKey();
			args[index++] = entry.getValue();
		}

		connection.sync().eval(
			SAVE_SCRIPT,
			ScriptOutputType.INTEGER,
			new String[] {
				sessionKey(session.tokenId()),
				activeUserKey(session.userId()),
				bySessionKey(session.sessionId()),
				properties.getKeyPrefix()
			},
			args
		);
	}

	@Override
	public Optional<RefreshTokenSession> findByTokenId(String tokenId) {
		RedisCommands<String, String> commands = connection.sync();
		Map<String, String> values = commands.hgetall(sessionKey(tokenId));
		if (values == null || values.isEmpty()) {
			return Optional.empty();
		}

		return Optional.of(fromHash(values));
	}

	@Override
	public Optional<RefreshTokenSession> findActiveByUserId(String userId) {
		if (userId == null || userId.isBlank()) {
			return Optional.empty();
		}
		return evalActiveSession(
			FIND_ACTIVE_BY_USER_SCRIPT,
			activeUserKey(userId)
		);
	}

	@Override
	public Optional<RefreshTokenSession> findActiveBySessionId(String sessionId) {
		if (sessionId == null || sessionId.isBlank()) {
			return Optional.empty();
		}
		return evalActiveSession(
			FIND_ACTIVE_BY_SESSION_SCRIPT,
			bySessionKey(sessionId)
		);
	}

	@Override
	public void revokeBySessionId(String sessionId, String reason) {
		if (sessionId == null || sessionId.isBlank()) {
			return;
		}
		connection.sync().eval(
			REVOKE_BY_SESSION_SCRIPT,
			ScriptOutputType.INTEGER,
			new String[] {bySessionKey(sessionId), properties.getKeyPrefix()},
			Instant.now().toString(),
			reason == null ? "" : reason
		);
	}

	@Override
	public void revokeByUserId(String userId, String reason) {
		if (userId == null || userId.isBlank()) {
			return;
		}
		connection.sync().eval(
			REVOKE_BY_USER_SCRIPT,
			ScriptOutputType.INTEGER,
			new String[] {activeUserKey(userId), properties.getKeyPrefix()},
			Instant.now().toString(),
			reason == null ? "" : reason
		);
	}

	@Override
	public Optional<Instant> rotateIfActive(
		String userId,
		String currentTokenId,
		RefreshTokenSession nextSession,
		String reason
	) {
		String activeKey = activeUserKey(userId);
		String bySession = bySessionKey(nextSession.sessionId());
		String currentSessionKey = sessionKey(currentTokenId);
		String nextSessionKey = sessionKey(nextSession.tokenId());

		RotateTargets targets = new RotateTargets(
			activeKey,
			bySession,
			currentSessionKey,
			currentTokenId,
			nextSessionKey,
			nextSession,
			reason
		);
		try (StatefulRedisConnection<String, String> txConnection = redisClient.connect()) {
			RedisCommands<String, String> txCommands = txConnection.sync();
			for (int attempt = 0; attempt < 3; attempt++) {
				RotateAttempt rotated = tryRotateOnce(txCommands, targets);
				if (rotated.kind() == RotateAttemptKind.SUCCESS) {
					return Optional.of(rotated.committedExpiresAt());
				}
				if (rotated.kind() == RotateAttemptKind.REJECTED) {
					return Optional.empty();
				}
			}
		}

		return Optional.empty();
	}

	@Override
	public Optional<Instant> rotateBySessionId(String sessionId, RefreshTokenSession nextSession, String reason) {
		if (sessionId == null || sessionId.isBlank() || !sessionId.equals(nextSession.sessionId())) {
			return Optional.empty();
		}
		RedisCommands<String, String> commands = connection.sync();
		for (int attempt = 0; attempt < 3; attempt++) {
			String currentTokenId = commands.get(bySessionKey(sessionId));
			if (currentTokenId == null || currentTokenId.isBlank()) {
				return Optional.empty();
			}
			Optional<Instant> committed = rotateIfActive(
				nextSession.userId(),
				currentTokenId,
				nextSession,
				reason
			);
			if (committed.isPresent()) {
				return committed;
			}
			String latestTokenId = commands.get(bySessionKey(sessionId));
			if (latestTokenId == null || latestTokenId.isBlank()) {
				return Optional.empty();
			}
			if (latestTokenId.equals(currentTokenId)) {
				return Optional.empty();
			}
		}
		return Optional.empty();
	}

	@SuppressWarnings("unchecked")
	private Optional<RefreshTokenSession> evalActiveSession(String script, String indexKey) {
		Object raw = connection.sync().eval(
			script,
			ScriptOutputType.MULTI,
			new String[] {indexKey, properties.getKeyPrefix()}
		);
		if (!(raw instanceof List<?> list) || list.isEmpty()) {
			return Optional.empty();
		}
		Map<String, String> values = flatListToMap((List<Object>) list);
		if (values.isEmpty()) {
			return Optional.empty();
		}
		RefreshTokenSession session = fromHash(values);
		if (session.isRevoked() || !session.expiresAt().isAfter(Instant.now())) {
			return Optional.empty();
		}
		return Optional.of(session);
	}

	private RotateAttempt tryRotateOnce(RedisCommands<String, String> commands, RotateTargets targets) {
		commands.watch(targets.activeKey(), targets.currentSessionKey(), targets.bySessionKey());
		String activeTokenId = commands.get(targets.activeKey());
		if (!targets.currentTokenId().equals(activeTokenId)) {
			commands.unwatch();
			return RotateAttempt.rejected();
		}

		Map<String, String> currentHash = commands.hgetall(targets.currentSessionKey());
		if (currentHash == null || currentHash.isEmpty()) {
			commands.unwatch();
			return RotateAttempt.rejected();
		}

		RefreshTokenSession current = fromHash(currentHash);
		Instant now = Instant.now();
		if (current.isRevoked() || !current.expiresAt().isAfter(now)) {
			commands.unwatch();
			return RotateAttempt.rejected();
		}

		RefreshTokenSession nextSession = targets.nextSession();
		Instant committedExpiresAt = nextSession.expiresAt();
		if (committedExpiresAt == null || !committedExpiresAt.isAfter(now)) {
			commands.unwatch();
			return RotateAttempt.rejected();
		}
		if (committedExpiresAt.isBefore(current.expiresAt())) {
			committedExpiresAt = current.expiresAt();
		}

		RefreshTokenSession committedNext = committedExpiresAt.equals(nextSession.expiresAt())
			? nextSession
			: new RefreshTokenSession(
				nextSession.tokenId(),
				nextSession.userId(),
				nextSession.sessionId(),
				committedExpiresAt,
				nextSession.issuedAt(),
				nextSession.revokedAt(),
				nextSession.revokedReason()
			);

		RefreshTokenSession revoked = new RefreshTokenSession(
			current.tokenId(),
			current.userId(),
			current.sessionId(),
			current.expiresAt(),
			current.issuedAt(),
			now,
			targets.reason()
		);

		commands.multi();
		commands.hset(targets.currentSessionKey(), toHash(revoked));
		commands.expire(targets.currentSessionKey(), ttlSeconds(revoked.expiresAt()));
		commands.hset(targets.nextSessionKey(), toHash(committedNext));
		commands.expire(targets.nextSessionKey(), ttlSeconds(committedNext.expiresAt()));
		commands.set(targets.activeKey(), committedNext.tokenId());
		commands.expire(targets.activeKey(), ttlSeconds(committedNext.expiresAt()));
		commands.set(targets.bySessionKey(), committedNext.tokenId());
		commands.expire(targets.bySessionKey(), ttlSeconds(committedNext.expiresAt()));
		TransactionResult result = commands.exec();
		if (result.wasDiscarded()) {
			return RotateAttempt.conflict();
		}
		return RotateAttempt.success(committedExpiresAt);
	}

	private enum RotateAttemptKind {
		SUCCESS,
		REJECTED,
		CONFLICT
	}

	private record RotateTargets(
		String activeKey,
		String bySessionKey,
		String currentSessionKey,
		String currentTokenId,
		String nextSessionKey,
		RefreshTokenSession nextSession,
		String reason
	) {
	}

	private record RotateAttempt(RotateAttemptKind kind, Instant committedExpiresAt) {

		private static RotateAttempt success(Instant committedExpiresAt) {
			return new RotateAttempt(RotateAttemptKind.SUCCESS, committedExpiresAt);
		}

		private static RotateAttempt rejected() {
			return new RotateAttempt(RotateAttemptKind.REJECTED, null);
		}

		private static RotateAttempt conflict() {
			return new RotateAttempt(RotateAttemptKind.CONFLICT, null);
		}
	}

	private Map<String, String> flatListToMap(List<Object> flat) {
		Map<String, String> values = new HashMap<>();
		for (int i = 0; i + 1 < flat.size(); i += 2) {
			Object key = flat.get(i);
			Object value = flat.get(i + 1);
			if (key != null && value != null) {
				values.put(key.toString(), value.toString());
			}
		}
		return values;
	}

	private Map<String, String> toHash(RefreshTokenSession session) {
		Map<String, String> values = new HashMap<>();
		values.put("tokenId", session.tokenId());
		values.put("userId", session.userId());
		values.put("sessionId", session.sessionId());
		values.put("expiresAt", session.expiresAt().toString());
		values.put("issuedAt", session.issuedAt().toString());
		values.put("revokedAt", session.revokedAt() == null ? "" : session.revokedAt().toString());
		values.put("revokedReason", session.revokedReason() == null ? "" : session.revokedReason());
		return values;
	}

	private RefreshTokenSession fromHash(Map<String, String> values) {
		return new RefreshTokenSession(
			values.get("tokenId"),
			values.get("userId"),
			values.get("sessionId"),
			Instant.parse(values.get("expiresAt")),
			Instant.parse(values.get("issuedAt")),
			parseInstant(values.get("revokedAt")),
			blankToNull(values.get("revokedReason"))
		);
	}

	private Instant parseInstant(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return Instant.parse(value);
	}

	private String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}

	private String sessionKey(String tokenId) {
		return properties.getKeyPrefix() + ":" + SESSION_PREFIX + tokenId;
	}

	private String activeUserKey(String userId) {
		return properties.getKeyPrefix() + ":" + ACTIVE_USER_PREFIX + userId;
	}

	private String bySessionKey(String sessionId) {
		return properties.getKeyPrefix() + ":" + BY_SESSION_PREFIX + sessionId;
	}

	private long ttlSeconds(Instant expiresAt) {
		long seconds = Duration.between(Instant.now(), expiresAt).getSeconds();
		return Math.max(1L, seconds);
	}
}
