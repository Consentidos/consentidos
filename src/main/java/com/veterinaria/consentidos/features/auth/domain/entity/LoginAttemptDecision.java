package com.veterinaria.consentidos.features.auth.domain.entity;

import java.time.Duration;

/** Outcome of reserving one login attempt. */
public sealed interface LoginAttemptDecision {

	record Allowed() implements LoginAttemptDecision {
	}

	record Blocked(Duration retryAfter) implements LoginAttemptDecision {

		public Blocked {
			if (retryAfter == null || retryAfter.isZero() || retryAfter.isNegative()) {
				throw new IllegalArgumentException("A block always has time left");
			}
		}
	}
}
