package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.RefreshSessionCommand;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.entity.TokenPair;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshSessionUseCaseTest {

    @Mock
    private JwtTokenService jwtTokenService;

    @Mock
    private RefreshTokenSessionRepository refreshTokenSessionRepository;

    @Mock
    private AuthUserRepository authUserRepository;

    @InjectMocks
    private RefreshSessionUseCase useCase;

    @Test
    void executeShouldRotateSessionAndReturnTokenPair() {
        Instant now = Instant.now();
        JwtTokenService.ParsedRefreshToken parsed = new JwtTokenService.ParsedRefreshToken(
            "user-1", "session-1", "token-old", now.plusSeconds(300)
        );
        RefreshTokenSession saved = new RefreshTokenSession(
            "token-old", "user-1", "session-1", now.plusSeconds(300), now.minusSeconds(60), null, null
        );
        AuthUser user = new AuthUser("user-1", "google-sub", "user@mail.com", "User", true);

        when(jwtTokenService.parseRefreshToken("refresh-value")).thenReturn(parsed);
        when(refreshTokenSessionRepository.findByTokenId("token-old")).thenReturn(Optional.of(saved));
        when(authUserRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));
        when(jwtTokenService.createAccessToken(user, "session-1"))
            .thenReturn(new JwtTokenService.SignedToken("access", now.plusSeconds(900), "access-id"));
        when(jwtTokenService.createRefreshToken(eq(user), eq("session-1"), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("refresh-new", now.plusSeconds(3600), "refresh-id"));
        when(refreshTokenSessionRepository.rotateIfActive(eq("user-1"), eq("token-old"), any(RefreshTokenSession.class), eq("rotated")))
            .thenReturn(true);

        TokenPair result = useCase.execute(new RefreshSessionCommand("refresh-value"));

        assertEquals("access", result.accessToken());
        assertEquals("refresh-new", result.refreshToken());
        assertEquals("Bearer", result.tokenType());
        assertEquals("session-1", result.sessionId());
        verify(refreshTokenSessionRepository).rotateIfActive(eq("user-1"), eq("token-old"), any(RefreshTokenSession.class), eq("rotated"));
    }

    @Test
    void executeShouldFailWhenRotationLosesRace() {
        Instant now = Instant.now();
        JwtTokenService.ParsedRefreshToken parsed = new JwtTokenService.ParsedRefreshToken(
            "user-1", "session-1", "token-old", now.plusSeconds(300)
        );
        RefreshTokenSession saved = new RefreshTokenSession(
            "token-old", "user-1", "session-1", now.plusSeconds(300), now.minusSeconds(60), null, null
        );
        AuthUser user = new AuthUser("user-1", "google-sub", "user@mail.com", "User", true);

        when(jwtTokenService.parseRefreshToken("refresh-value")).thenReturn(parsed);
        when(refreshTokenSessionRepository.findByTokenId("token-old")).thenReturn(Optional.of(saved));
        when(authUserRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));
        when(jwtTokenService.createAccessToken(user, "session-1"))
            .thenReturn(new JwtTokenService.SignedToken("access", now.plusSeconds(900), "access-id"));
        when(jwtTokenService.createRefreshToken(eq(user), eq("session-1"), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("refresh-new", now.plusSeconds(3600), "refresh-id"));
        when(refreshTokenSessionRepository.rotateIfActive(eq("user-1"), eq("token-old"), any(RefreshTokenSession.class), eq("rotated")))
            .thenReturn(false);

        SecurityException ex = assertThrows(SecurityException.class,
            () -> useCase.execute(new RefreshSessionCommand("refresh-value")));

        assertEquals("Refresh token already revoked", ex.getMessage());
    }

    @Test
    void executeShouldFailWhenSessionExpired() {
        Instant now = Instant.now();
        JwtTokenService.ParsedRefreshToken parsed = new JwtTokenService.ParsedRefreshToken(
            "user-1", "session-1", "token-old", now.minusSeconds(1)
        );
        RefreshTokenSession expired = new RefreshTokenSession(
            "token-old", "user-1", "session-1", now.minusSeconds(1), now.minusSeconds(3600), null, null
        );

        when(jwtTokenService.parseRefreshToken("refresh-value")).thenReturn(parsed);
        when(refreshTokenSessionRepository.findByTokenId("token-old")).thenReturn(Optional.of(expired));

        SecurityException ex = assertThrows(SecurityException.class,
            () -> useCase.execute(new RefreshSessionCommand("refresh-value")));

        assertEquals("Refresh token expired", ex.getMessage());
        verify(refreshTokenSessionRepository).revoke("token-old", "expired");
    }

    @Test
    void executeShouldFailWhenRotateIfActiveReturnsFalse() {
        Instant now = Instant.now();
        JwtTokenService.ParsedRefreshToken parsed = new JwtTokenService.ParsedRefreshToken(
            "user-1", "session-1", "token-old", now.plusSeconds(300)
        );
        RefreshTokenSession saved = new RefreshTokenSession(
            "token-old", "user-1", "session-1", now.plusSeconds(300), now.minusSeconds(60), null, null
        );
        AuthUser user = new AuthUser("user-1", "google-sub", "user@mail.com", "User", true);

        when(jwtTokenService.parseRefreshToken("refresh-value")).thenReturn(parsed);
        when(refreshTokenSessionRepository.findByTokenId("token-old")).thenReturn(Optional.of(saved));
        when(authUserRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));
        when(jwtTokenService.createAccessToken(user, "session-1"))
            .thenReturn(new JwtTokenService.SignedToken("access", now.plusSeconds(900), "access-id"));
        when(jwtTokenService.createRefreshToken(eq(user), eq("session-1"), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("refresh-new", now.plusSeconds(3600), "refresh-id"));
        when(refreshTokenSessionRepository.rotateIfActive(eq("user-1"), eq("token-old"), any(RefreshTokenSession.class), eq("rotated")))
            .thenReturn(false);

        SecurityException ex = assertThrows(SecurityException.class,
            () -> useCase.execute(new RefreshSessionCommand("refresh-value")));

        assertEquals("Refresh token already revoked", ex.getMessage());
    }
}


