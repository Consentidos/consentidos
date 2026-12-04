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
import java.util.Map;
import java.util.Optional;

@Component
public class RedisRefreshTokenSessionRepositoryAdapter implements RefreshTokenSessionRepository {

	private static final String SESSION_PREFIX = "refresh:session:";
	private static final String ACTIVE_USER_PREFIX = "refresh:active-user:";
	private static final String BY_SESSION_PREFIX = "refresh:by-session:";

	/** Deletes the key only while it still holds the given value, as one atomic server-side step. */
	private static final String DELETE_IF_EQUALS_SCRIPT =
		"if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end return 0";

	/**
	 * Writes the session hash, its TTL, the active-user pointer, and the sessionId→tokenId index
	 * as one indivisible step.
	 * KEYS[1]=session, KEYS[2]=active-user, KEYS[3]=by-session;
	 * ARGV[1]=ttlSeconds, ARGV[2]=tokenId, ARGV[3..]=hash pairs.
	 */
	private static final String SAVE_SCRIPT = """
		redis.call('HSET', KEYS[1], unpack(ARGV, 3))
		redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
		redis.call('SET', KEYS[2], ARGV[2], 'EX', tonumber(ARGV[1]))
		redis.call('SET', KEYS[3], ARGV[2], 'EX', tonumber(ARGV[1]))
		return 1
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
		String[] args = new String[2 + hash.size() * 2];
		args[0] = Long.toString(ttlSeconds(session.expiresAt()));
		args[1] = session.tokenId();
		int index = 2;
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
				bySessionKey(session.sessionId())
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
		RedisCommands<String, String> commands = connection.sync();
		String tokenId = commands.get(activeUserKey(userId));
		return resolveActiveToken(tokenId);
	}

	@Override
	public Optional<RefreshTokenSession> findActiveBySessionId(String sessionId) {
		RedisCommands<String, String> commands = connection.sync();
		String tokenId = commands.get(bySessionKey(sessionId));
		return resolveActiveToken(tokenId);
	}

	@Override
	public void revoke(String tokenId, String reason) {
		RedisCommands<String, String> commands = connection.sync();
		Optional<RefreshTokenSession> existing = findByTokenId(tokenId);
		if (existing.isEmpty()) {
			return;
		}

		RefreshTokenSession session = existing.get();
		RefreshTokenSession revoked = new RefreshTokenSession(
			session.tokenId(),
			session.userId(),
			session.sessionId(),
			session.expiresAt(),
			session.issuedAt(),
			Instant.now(),
			reason
		);

		String redisSessionKey = sessionKey(tokenId);
		commands.hset(redisSessionKey, toHash(revoked));
		commands.expire(redisSessionKey, ttlSeconds(revoked.expiresAt()));

		commands.eval(
			DELETE_IF_EQUALS_SCRIPT,
			ScriptOutputType.INTEGER,
			new String[] {activeUserKey(revoked.userId())},
			tokenId
		);
		commands.eval(
			DELETE_IF_EQUALS_SCRIPT,
			ScriptOutputType.INTEGER,
			new String[] {bySessionKey(revoked.sessionId())},
			tokenId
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
	public boolean rotateIfActive(String userId, String currentTokenId, RefreshTokenSession nextSession, String reason) {
		String activeKey = activeUserKey(userId);
		String bySession = bySessionKey(nextSession.sessionId());
		String currentSessionKey = sessionKey(currentTokenId);
		String nextSessionKey = sessionKey(nextSession.tokenId());

		try (StatefulRedisConnection<String, String> txConnection = redisClient.connect()) {
			RedisCommands<String, String> txCommands = txConnection.sync();
			for (int attempt = 0; attempt < 3; attempt++) {
				Boolean rotated = tryRotateOnce(
					txCommands,
					activeKey,
					bySession,
					currentSessionKey,
					currentTokenId,
					nextSessionKey,
					nextSession,
					reason
				);
				if (Boolean.TRUE.equals(rotated)) {
					return true;
				}
				if (Boolean.FALSE.equals(rotated)) {
					return false;
				}
			}
		}

		return false;
	}

	private Optional<RefreshTokenSession> resolveActiveToken(String tokenId) {
		if (tokenId == null || tokenId.isBlank()) {
			return Optional.empty();
		}
		return findByTokenId(tokenId)
			.filter(session -> !session.isRevoked() && !session.expiresAt().isBefore(Instant.now()));
	}

	private Boolean tryRotateOnce(
		RedisCommands<String, String> commands,
		String activeKey,
		String bySessionKey,
		String currentSessionKey,
		String currentTokenId,
		String nextSessionKey,
		RefreshTokenSession nextSession,
		String reason
	) {
		commands.watch(activeKey, currentSessionKey, bySessionKey);
		String activeTokenId = commands.get(activeKey);
		if (!currentTokenId.equals(activeTokenId)) {
			commands.unwatch();
			return false;
		}

		Map<String, String> currentHash = commands.hgetall(currentSessionKey);
		if (currentHash == null || currentHash.isEmpty()) {
			commands.unwatch();
			return false;
		}

		RefreshTokenSession current = fromHash(currentHash);
		if (current.isRevoked() || current.expiresAt().isBefore(Instant.now())) {
			commands.unwatch();
			return false;
		}

		RefreshTokenSession revoked = new RefreshTokenSession(
			current.tokenId(),
			current.userId(),
			current.sessionId(),
			current.expiresAt(),
			current.issuedAt(),
			Instant.now(),
			reason
		);

		commands.multi();
		commands.hset(currentSessionKey, toHash(revoked));
		commands.expire(currentSessionKey, ttlSeconds(revoked.expiresAt()));
		commands.hset(nextSessionKey, toHash(nextSession));
		commands.expire(nextSessionKey, ttlSeconds(nextSession.expiresAt()));
		commands.set(activeKey, nextSession.tokenId());
		commands.expire(activeKey, ttlSeconds(nextSession.expiresAt()));
		commands.set(bySessionKey, nextSession.tokenId());
		commands.expire(bySessionKey, ttlSeconds(nextSession.expiresAt()));
		TransactionResult result = commands.exec();
		if (result.wasDiscarded()) {
			return null;
		}
		return true;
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
