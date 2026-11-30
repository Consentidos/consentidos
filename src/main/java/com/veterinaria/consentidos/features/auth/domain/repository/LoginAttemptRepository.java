package com.veterinaria.consentidos.features.auth.domain.repository;

import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptDecision;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptKey;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;

public interface LoginAttemptRepository {

	/**
	 * Reserves one attempt for the key in a single indivisible step: it decides whether the key is
	 * blocked and counts the attempt, so simultaneous callers can never exceed the policy.
	 */
	LoginAttemptDecision acquire(LoginAttemptKey key, LoginAttemptPolicy policy);

	/** Gives back one reserved attempt. Never lowers a count below zero or lifts a block. */
	void release(LoginAttemptKey key);

	void clear(LoginAttemptKey key);
}
