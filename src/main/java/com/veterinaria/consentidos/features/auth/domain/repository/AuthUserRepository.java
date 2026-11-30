package com.veterinaria.consentidos.features.auth.domain.repository;

import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;

import java.util.Optional;

public interface AuthUserRepository {
    Optional<AuthUser> findActiveByGoogleSub(String googleSub);

    Optional<AuthUser> findActiveByEmail(String email);

    Optional<AuthUser> findActiveByUserId(String userId);

    /**
     * Persist the Google subject on a pre-registered user that still has none.
     * Idempotent when the same subject is already stored; rejects a different one.
     */
    AuthUser bindGoogleSub(String userId, String googleSub);
}
