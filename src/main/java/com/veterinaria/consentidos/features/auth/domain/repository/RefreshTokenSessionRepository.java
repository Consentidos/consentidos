package com.veterinaria.consentidos.features.auth.domain.repository;

import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;

import java.time.Instant;
import java.util.Optional;

public interface RefreshTokenSessionRepository {
    /**
     * Persists {@code session} as the sole active session for its userId: any previous active
     * token is revoked and its by-session index cleared in the same atomic step.
     */
    void save(RefreshTokenSession session);

    Optional<RefreshTokenSession> findByTokenId(String tokenId);

    Optional<RefreshTokenSession> findActiveByUserId(String userId);

    /**
     * Active session for the opaque browser cookie value. Requires the resolved token to also be
     * the user's {@code active-user} pointer (single-session enforcement).
     */
    Optional<RefreshTokenSession> findActiveBySessionId(String sessionId);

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

    /**
     * Rotates {@code currentTokenId} to {@code nextSession} when it is still the active token.
     * Rejects expired replacements and never shortens expiry versus the current session.
     *
     * @return committed {@code expiresAt} when rotation succeeds; empty when not rotatable
     */
    Optional<Instant> rotateIfActive(
        String userId,
        String currentTokenId,
        RefreshTokenSession nextSession,
        String reason
    );

    /**
     * Atomically resolves the current token for {@code sessionId} and rotates it to {@code nextSession}.
     * Does not trust a previously loaded tokenId, so a concurrent refresh cannot force a spurious failure
     * after a stale find. Rejects expired replacements and never shortens expiry versus the current session.
     *
     * @return committed {@code expiresAt} when rotation succeeds; empty when missing or not rotatable
     */
    Optional<Instant> rotateBySessionId(String sessionId, RefreshTokenSession nextSession, String reason);
}

