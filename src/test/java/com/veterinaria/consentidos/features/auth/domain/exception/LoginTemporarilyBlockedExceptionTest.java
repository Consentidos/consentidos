package com.veterinaria.consentidos.features.auth.domain.exception;

import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptDecision;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LoginTemporarilyBlockedExceptionTest {

    @Test
    void retryAfterShouldRoundUpToWholeSeconds() {
        assertEquals(898, new LoginTemporarilyBlockedException(Duration.ofMillis(897_100)).retryAfterSeconds());
        assertEquals(900, new LoginTemporarilyBlockedException(Duration.ofSeconds(900)).retryAfterSeconds());
    }

    @Test
    void retryAfterShouldBeAtLeastOneSecond() {
        assertEquals(1, new LoginTemporarilyBlockedException(Duration.ofMillis(200)).retryAfterSeconds());
    }

    @Test
    void theMessageShouldSayTheBlockIsTemporary() {
        assertEquals("Login temporarily blocked",
            new LoginTemporarilyBlockedException(Duration.ofSeconds(5)).getMessage());
    }

    @Test
    void aBlockedDecisionShouldRejectANonPositiveWait() {
        assertThrows(IllegalArgumentException.class, () -> new LoginAttemptDecision.Blocked(Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new LoginAttemptDecision.Blocked(Duration.ofSeconds(-1)));
    }
}
