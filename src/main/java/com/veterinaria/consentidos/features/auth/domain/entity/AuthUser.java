package com.veterinaria.consentidos.features.auth.domain.entity;

/**
 * Local authenticated user model.
 *
 * <p>The canonical identifier is the internal userId. {@code googleSub} is the Google subject
 * bound on first successful login; it may be null for users provisioned only by email.
 */
public record AuthUser(
    String userId,
    String googleSub,
    String email,
    String displayName,
    boolean active
) {
}
