package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Local-profile store. A single monitor guards both maps, so the active-session link and the
 * sessions it points to can never be observed or changed half way by another thread.
 */
@Component
@Profile("local & !external-storage")
public class InMemoryRefreshTokenSessionRepositoryAdapter implements RefreshTokenSessionRepository {

    private final Object lock = new Object();
    private final Map<String, RefreshTokenSession> sessions = new HashMap<>();
    private final Map<String, String> activeTokenByUserId = new HashMap<>();

    @Override
    public void save(RefreshTokenSession session) {
        synchronized (lock) {
            sessions.put(session.tokenId(), session);
            activeTokenByUserId.put(session.userId(), session.tokenId());
        }
    }

    @Override
    public Optional<RefreshTokenSession> findByTokenId(String tokenId) {
        synchronized (lock) {
            return Optional.ofNullable(sessions.get(tokenId));
        }
    }

    @Override
    public Optional<RefreshTokenSession> findActiveByUserId(String userId) {
        synchronized (lock) {
            String tokenId = activeTokenByUserId.get(userId);
            RefreshTokenSession session = tokenId == null ? null : sessions.get(tokenId);
            if (session != null && isActive(session)) {
                return Optional.of(session);
            }
            activeTokenByUserId.remove(userId);
            return Optional.empty();
        }
    }

    @Override
    public void revoke(String tokenId, String reason) {
        synchronized (lock) {
            RefreshTokenSession session = sessions.get(tokenId);
            if (session == null) {
                return;
            }
            sessions.put(tokenId, revoked(session, reason));
            activeTokenByUserId.remove(session.userId(), tokenId);
        }
    }

    @Override
    public void revokeByUserId(String userId, String reason) {
        synchronized (lock) {
            String tokenId = activeTokenByUserId.get(userId);
            if (tokenId != null) {
                revoke(tokenId, reason);
            }
        }
    }

    @Override
    public boolean rotateIfActive(String userId, String currentTokenId, RefreshTokenSession nextSession, String reason) {
        synchronized (lock) {
            RefreshTokenSession current = sessions.get(currentTokenId);
            if (!currentTokenId.equals(activeTokenByUserId.get(userId)) || current == null || !isActive(current)) {
                return false;
            }

            sessions.put(currentTokenId, revoked(current, reason));
            sessions.put(nextSession.tokenId(), nextSession);
            activeTokenByUserId.put(userId, nextSession.tokenId());
            return true;
        }
    }

    private static boolean isActive(RefreshTokenSession session) {
        return !session.isRevoked() && !session.expiresAt().isBefore(Instant.now());
    }

    private static RefreshTokenSession revoked(RefreshTokenSession session, String reason) {
        return new RefreshTokenSession(
            session.tokenId(),
            session.userId(),
            session.sessionId(),
            session.expiresAt(),
            session.issuedAt(),
            Instant.now(),
            reason
        );
    }
}
