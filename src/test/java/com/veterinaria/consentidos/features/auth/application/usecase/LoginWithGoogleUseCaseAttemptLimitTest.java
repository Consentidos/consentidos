package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.LoginWithGoogleCommand;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.entity.GoogleIdentity;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicies;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.exception.LoginTemporarilyBlockedException;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.GoogleIdentityVerifier;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter.InMemoryLoginAttemptRepositoryAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The login against a real attempt store: what a success does, and does not, erase. */
class LoginWithGoogleUseCaseAttemptLimitTest {

    private static final String IP = "203.0.113.7";

    private final GoogleIdentityVerifier verifier = mock(GoogleIdentityVerifier.class);
    private final AuthUserRepository users = mock(AuthUserRepository.class);
    private final JwtTokenService tokens = mock(JwtTokenService.class);
    private LoginWithGoogleUseCase useCase;

    @BeforeEach
    void setUp() {
        LoginAttemptPolicy address = new LoginAttemptPolicy(3, Duration.ofSeconds(120), Duration.ofSeconds(900));
        LoginAttemptPolicy account = new LoginAttemptPolicy(3, Duration.ofSeconds(120), Duration.ofSeconds(900));
        useCase = new LoginWithGoogleUseCase(
            verifier,
            users,
            tokens,
            mock(RefreshTokenSessionRepository.class),
            new InMemoryLoginAttemptRepositoryAdapter(),
            new LoginAttemptPolicies(address, account)
        );
        when(verifier.verifyIdToken("bad")).thenThrow(new SecurityException("Invalid Google id_token"));
        when(verifier.verifyIdToken("good")).thenReturn(
            new GoogleIdentity("sub-1", "user@mail.com", "User", null, "issuer", "aud"));
        AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);
        when(users.findActiveByGoogleSub("sub-1")).thenReturn(Optional.of(user));
        when(tokens.createAccessToken(eq(user), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("access", Instant.now().plusSeconds(900), "a-1"));
        when(tokens.createRefreshToken(eq(user), any(String.class), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("refresh", Instant.now().plusSeconds(3600), "r-1"));
    }

    private void login(String idToken) {
        useCase.execute(new LoginWithGoogleCommand(idToken, IP));
    }

    @Test
    void aSuccessfulLoginShouldNotEraseTheFailuresCountedForItsAddress() {
        assertThrows(SecurityException.class, () -> login("bad"));
        assertThrows(SecurityException.class, () -> login("bad"));

        login("good");

        // Three failures in the window, success in between or not: the next attempt is blocked.
        assertThrows(SecurityException.class, () -> login("bad"));
        assertThrows(LoginTemporarilyBlockedException.class, () -> login("good"));
    }

    @Test
    void anAddressBlockShouldHoldWhateverTokenTheAttemptCarries() {
        for (int i = 0; i < 3; i++) {
            assertThrows(SecurityException.class, () -> login("bad"));
        }

        assertThrows(LoginTemporarilyBlockedException.class, () -> login("good"));
        assertThrows(LoginTemporarilyBlockedException.class, () -> login("bad"));
    }
}
