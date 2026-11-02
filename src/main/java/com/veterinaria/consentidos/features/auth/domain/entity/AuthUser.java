package com.veterinaria.consentidos.features.auth.domain.entity;

/**
 * Local authenticated user model.
 *
 * <p>The canonical identifier is the internal userId; googleSub is an external identity reference.
 */
public record AuthUser(
    String userId,
    String googleSub,
    String email,
    String displayName,
    boolean active
) {
}

