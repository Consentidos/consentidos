package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.LogoutCommand;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LogoutUseCaseTest {

    @Mock
    private JwtTokenService jwtTokenService;

    @Mock
    private RefreshTokenSessionRepository refreshTokenSessionRepository;

    @InjectMocks
    private LogoutUseCase useCase;

    @Test
    void executeShouldRevokeSessionWhenRefreshTokenIsValid() {
        JwtTokenService.ParsedRefreshToken parsed = new JwtTokenService.ParsedRefreshToken(
            "user-1", "session-1", "token-1", Instant.now().plusSeconds(600)
        );
        when(jwtTokenService.parseRefreshToken("refresh")).thenReturn(parsed);
        when(refreshTokenSessionRepository.findByTokenId("token-1")).thenReturn(Optional.of(
            new RefreshTokenSession("token-1", "user-1", "session-1", Instant.now().plusSeconds(600), Instant.now(), null, null)
        ));

        useCase.execute(new LogoutCommand("refresh"));

        verify(refreshTokenSessionRepository).revoke("token-1", "logout");
    }

    @Test
    void executeShouldFailWhenSessionDoesNotExistOrAlreadyRevoked() {
        JwtTokenService.ParsedRefreshToken parsed = new JwtTokenService.ParsedRefreshToken(
            "user-1", "session-1", "token-1", Instant.now().plusSeconds(600)
        );
        when(jwtTokenService.parseRefreshToken("refresh")).thenReturn(parsed);
        when(refreshTokenSessionRepository.findByTokenId("token-1")).thenReturn(Optional.empty());

        assertThrows(SecurityException.class, () -> useCase.execute(new LogoutCommand("refresh")));
    }
}

