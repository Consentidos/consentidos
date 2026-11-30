package com.veterinaria.consentidos.features.auth.domain.entity;

/** One policy per kind of {@link LoginAttemptKey}: the network address and the Google account. */
public record LoginAttemptPolicies(
	LoginAttemptPolicy address,
	LoginAttemptPolicy account
) {
}
