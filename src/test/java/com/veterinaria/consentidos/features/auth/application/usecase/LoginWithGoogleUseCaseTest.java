package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.LoginWithGoogleCommand;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.entity.GoogleIdentity;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptState;
import com.veterinaria.consentidos.features.auth.domain.entity.TokenPair;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.GoogleIdentityVerifier;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.domain.repository.LoginAttemptRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginWithGoogleUseCaseTest {

    @Mock
    private GoogleIdentityVerifier googleIdentityVerifier;

    @Mock
    private AuthUserRepository authUserRepository;

    @Mock
    private JwtTokenService jwtTokenService;

    @Mock
    private RefreshTokenSessionRepository refreshTokenSessionRepository;

    @Mock
    private LoginAttemptRepository loginAttemptRepository;

    private LoginWithGoogleUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new LoginWithGoogleUseCase(
            googleIdentityVerifier,
            authUserRepository,
            jwtTokenService,
            refreshTokenSessionRepository,
            loginAttemptRepository,
            new LoginAttemptPolicy(3, Duration.ofSeconds(120), Duration.ofSeconds(900))
        );
    }

    @Test
    void executeShouldFailWhenBlocked() {
        GoogleIdentity identity = new GoogleIdentity("sub-1", "user@mail.com", true, "User", null, "issuer", "aud");
        Instant now = Instant.now();
        LoginAttemptState blocked = new LoginAttemptState(
            "sub-1:device-1", "sub-1", "device-1", "ip", "ua", 3,
            now.minusSeconds(10), now.minusSeconds(1), now.plusSeconds(120), now.plusSeconds(120)
        );

        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity);
        when(loginAttemptRepository.findByKey("preauth:device-1:1.1.1.1")).thenReturn(Optional.empty());
        when(loginAttemptRepository.findByKey("sub-1:device-1")).thenReturn(Optional.of(blocked));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> useCase.execute(new LoginWithGoogleCommand("id-token", "device-1", "1.1.1.1", "agent")));

        assertEquals("Login temporarily blocked", ex.getMessage());
        verify(authUserRepository, never()).findActiveByGoogleSub(any());
    }

    @Test
    void executeShouldRegisterFailureWhenGoogleTokenIsInvalid() {
        when(loginAttemptRepository.findByKey("preauth:device-1:1.1.1.1")).thenReturn(Optional.empty());
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenThrow(new SecurityException("Invalid Google id_token"));

        assertThrows(SecurityException.class,
            () -> useCase.execute(new LoginWithGoogleCommand("id-token", "device-1", "1.1.1.1", "agent")));

        verify(loginAttemptRepository).registerFailure(
            eq("preauth:device-1:1.1.1.1"),
            eq("unknown"),
            eq("device-1"),
            eq("1.1.1.1"),
            eq("agent"),
            any(LoginAttemptPolicy.class)
        );
    }

    @Test
    void executeShouldRegisterFailureWhenUserIsNotFound() {
        GoogleIdentity identity = new GoogleIdentity("sub-1", "user@mail.com", true, "User", null, "issuer", "aud");

        when(loginAttemptRepository.findByKey("preauth:device-1:1.1.1.1")).thenReturn(Optional.empty());
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity);
        when(loginAttemptRepository.findByKey("sub-1:device-1")).thenReturn(Optional.empty());
        when(authUserRepository.findActiveByGoogleSub("sub-1")).thenReturn(Optional.empty());

        SecurityException ex = assertThrows(SecurityException.class,
            () -> useCase.execute(new LoginWithGoogleCommand("id-token", "device-1", "1.1.1.1", "agent")));

        assertEquals("Invalid login credentials", ex.getMessage());
        verify(loginAttemptRepository).registerFailure(
            eq("sub-1:device-1"),
            eq("sub-1"),
            eq("device-1"),
            eq("1.1.1.1"),
            eq("agent"),
            any(LoginAttemptPolicy.class)
        );
    }

    @Test
    void executeShouldIssueTokensAndClearAttempts() {
        Instant now = Instant.now();
        GoogleIdentity identity = new GoogleIdentity("sub-1", "user@mail.com", true, "User", null, "issuer", "aud");
        AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);

        when(loginAttemptRepository.findByKey("preauth:device-1:1.1.1.1")).thenReturn(Optional.empty());
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity);
        when(loginAttemptRepository.findByKey("sub-1:device-1")).thenReturn(Optional.empty());
        when(authUserRepository.findActiveByGoogleSub("sub-1")).thenReturn(Optional.of(user));
        when(jwtTokenService.createAccessToken(eq(user), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("access", now.plusSeconds(900), "a-1"));
        when(jwtTokenService.createRefreshToken(eq(user), any(String.class), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("refresh", now.plusSeconds(3600), "r-1"));

        TokenPair pair = useCase.execute(new LoginWithGoogleCommand("id-token", "device-1", "1.1.1.1", "agent"));

        assertEquals("access", pair.accessToken());
        assertEquals("refresh", pair.refreshToken());
        assertEquals("Bearer", pair.tokenType());
        verify(refreshTokenSessionRepository).revokeByUserId("user-1", "single_session_replaced");
        verify(refreshTokenSessionRepository).save(any());
        verify(loginAttemptRepository).clear("preauth:device-1:1.1.1.1");
        verify(loginAttemptRepository).clear("sub-1:device-1");
    }

    @Test
    void executeShouldFailEarlyWhenPreAuthBucketIsBlocked() {
        Instant now = Instant.now();
        LoginAttemptState blocked = new LoginAttemptState(
            "preauth:device-1:1.1.1.1", "unknown", "device-1", "ip", "ua", 3,
            now.minusSeconds(10), now.minusSeconds(1), now.plusSeconds(120), now.plusSeconds(120)
        );
        when(loginAttemptRepository.findByKey("preauth:device-1:1.1.1.1")).thenReturn(Optional.of(blocked));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> useCase.execute(new LoginWithGoogleCommand("id-token", "device-1", "1.1.1.1", "agent")));

        assertEquals("Login temporarily blocked", ex.getMessage());
        verify(googleIdentityVerifier, never()).verifyIdToken(any());
    }
}



