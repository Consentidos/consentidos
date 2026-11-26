package com.veterinaria.consentidos.features.auth.domain.repository;

import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptDecision;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptKey;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptState;

import java.util.Optional;

public interface LoginAttemptRepository {

	/**
	 * Reserves one attempt for the key in a single indivisible step: it decides whether the key is
	 * blocked and counts the attempt, so simultaneous callers can never exceed the policy.
	 */
	LoginAttemptDecision acquire(LoginAttemptKey key, LoginAttemptPolicy policy);

	/** Gives back one reserved attempt. Never lowers a count below zero or lifts a block. */
	void release(LoginAttemptKey key);

	void clear(LoginAttemptKey key);

	Optional<LoginAttemptState> findByKey(String key);

	void registerFailure(
		String key,
		String userHint,
		String deviceId,
		String clientIp,
		String userAgent,
		LoginAttemptPolicy policy
	);

	void clear(String key);
}
