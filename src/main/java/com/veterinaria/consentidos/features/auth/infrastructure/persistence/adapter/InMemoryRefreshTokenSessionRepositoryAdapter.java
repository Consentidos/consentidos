package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
@Profile("local & !external-storage")
public class InMemoryRefreshTokenSessionRepositoryAdapter implements RefreshTokenSessionRepository {

    private final ConcurrentMap<String, RefreshTokenSession> sessions = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, String> activeTokenByUserId = new ConcurrentHashMap<>();

    @Override
    public void save(RefreshTokenSession session) {
        sessions.put(session.tokenId(), session);
        activeTokenByUserId.put(session.userId(), session.tokenId());
    }

    @Override
    public Optional<RefreshTokenSession> findByTokenId(String tokenId) {
        return Optional.ofNullable(sessions.get(tokenId));
    }

    @Override
    public Optional<RefreshTokenSession> findActiveByUserId(String userId) {
        String tokenId = activeTokenByUserId.get(userId);
        if (tokenId == null) {
            return Optional.empty();
        }
        return findByTokenId(tokenId);
    }

    @Override
    public void revoke(String tokenId, String reason) {
        sessions.computeIfPresent(tokenId, (key, old) -> new RefreshTokenSession(
            old.tokenId(),
            old.userId(),
            old.sessionId(),
            old.expiresAt(),
            old.issuedAt(),
            Instant.now(),
            reason
        ));

        RefreshTokenSession session = sessions.get(tokenId);
        if (session != null && tokenId.equals(activeTokenByUserId.get(session.userId()))) {
            activeTokenByUserId.remove(session.userId());
        }
    }

    @Override
    public void revokeByUserId(String userId, String reason) {
        String tokenId = activeTokenByUserId.get(userId);
        if (tokenId != null) {
            revoke(tokenId, reason);
        }
    }

    @Override
    public boolean rotateIfActive(String userId, String currentTokenId, RefreshTokenSession nextSession, String reason) {
        synchronized (activeTokenByUserId) {
            String activeTokenId = activeTokenByUserId.get(userId);
            if (!currentTokenId.equals(activeTokenId)) {
                return false;
            }

            RefreshTokenSession current = sessions.get(currentTokenId);
            if (current == null || current.isRevoked() || current.expiresAt().isBefore(Instant.now())) {
                return false;
            }

            sessions.computeIfPresent(currentTokenId, (key, session) -> new RefreshTokenSession(
                session.tokenId(),
                session.userId(),
                session.sessionId(),
                session.expiresAt(),
                session.issuedAt(),
                Instant.now(),
                reason
            ));
            sessions.put(nextSession.tokenId(), nextSession);
            activeTokenByUserId.put(userId, nextSession.tokenId());
            return true;
        }
    }
}

