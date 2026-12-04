package com.veterinaria.consentidos.features.auth.domain.repository;

import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;

import java.util.Optional;

public interface RefreshTokenSessionRepository {
    void save(RefreshTokenSession session);

    Optional<RefreshTokenSession> findByTokenId(String tokenId);

    Optional<RefreshTokenSession> findActiveByUserId(String userId);

    /**
     * Active (non-revoked, non-expired) session whose logical {@code sessionId} matches the
     * opaque browser cookie value.
     */
    Optional<RefreshTokenSession> findActiveBySessionId(String sessionId);

    void revoke(String tokenId, String reason);

    /**
     * Atomically revokes whatever token the {@code sessionId} index currently points to.
     * Missing or already-cleared session is a no-op.
     */
    void revokeBySessionId(String sessionId, String reason);

    /**
     * Atomically revokes whatever token the active-user index currently points to.
     * Missing or already-cleared user is a no-op.
     */
    void revokeByUserId(String userId, String reason);

    boolean rotateIfActive(
        String userId,
        String currentTokenId,
        RefreshTokenSession nextSession,
        String reason
    );
}

