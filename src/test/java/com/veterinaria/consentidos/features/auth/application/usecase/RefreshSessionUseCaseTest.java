package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.RefreshSessionCommand;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthSessionOutcome;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshSessionUseCaseTest {

	@Mock
	private JwtTokenService jwtTokenService = mock(JwtTokenService.class);

	@Mock
	private RefreshTokenSessionRepository refreshTokenSessionRepository =
		mock(RefreshTokenSessionRepository.class);

	@Mock
	private AuthUserRepository authUserRepository = mock(AuthUserRepository.class);

	@InjectMocks
	private RefreshSessionUseCase useCase;

	@Test
	void executeShouldRotateBySessionIdAndReturnSessionOutcome() {
		Instant now = Instant.now();
		RefreshTokenSession saved = new RefreshTokenSession(
			"token-old", "user-1", "session-1", now.plusSeconds(300), now.minusSeconds(60), null, null
		);
		AuthUser user = new AuthUser("user-1", "google-sub", "user@mail.com", "User", true);

		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(saved));
		when(authUserRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));
		when(jwtTokenService.createRefreshToken(eq(user), eq("session-1"), any(String.class)))
			.thenReturn(new JwtTokenService.SignedToken("refresh-new", now.plusSeconds(3600), "refresh-id"));
		when(refreshTokenSessionRepository.rotateBySessionId(eq("session-1"), any(RefreshTokenSession.class), eq("rotated")))
			.thenReturn(true);

		AuthSessionOutcome result = useCase.execute(new RefreshSessionCommand("session-1"));

		assertEquals("session-1", result.sessionId());
		assertEquals(now.plusSeconds(3600), result.sessionExpiresAt());
		verify(refreshTokenSessionRepository).rotateBySessionId(eq("session-1"), any(RefreshTokenSession.class), eq("rotated"));
	}

	@Test
	void executeShouldFailWhenRotationLosesRace() {
		Instant now = Instant.now();
		RefreshTokenSession saved = new RefreshTokenSession(
			"token-old", "user-1", "session-1", now.plusSeconds(300), now.minusSeconds(60), null, null
		);
		AuthUser user = new AuthUser("user-1", "google-sub", "user@mail.com", "User", true);

		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(saved));
		when(authUserRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));
		when(jwtTokenService.createRefreshToken(eq(user), eq("session-1"), any(String.class)))
			.thenReturn(new JwtTokenService.SignedToken("refresh-new", now.plusSeconds(3600), "refresh-id"));
		when(refreshTokenSessionRepository.rotateBySessionId(eq("session-1"), any(RefreshTokenSession.class), eq("rotated")))
			.thenReturn(false);

		assertThrows(AuthenticationFailedException.class, () -> useCase.execute(new RefreshSessionCommand("session-1")));
	}

	@Test
	void executeShouldFailWhenSessionMissing() {
		when(refreshTokenSessionRepository.findActiveBySessionId("missing")).thenReturn(Optional.empty());

		assertThrows(AuthenticationFailedException.class, () -> useCase.execute(new RefreshSessionCommand("missing")));
	}

	@Test
	void should_fail_when_userIsInactiveOrMissing() {
		Instant now = Instant.now();
		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(
			new RefreshTokenSession("token-old", "user-1", "session-1", now.plusSeconds(300), now, null, null)
		));
		when(authUserRepository.findActiveByUserId("user-1")).thenReturn(Optional.empty());

		AuthenticationFailedException error = assertThrows(
			AuthenticationFailedException.class, () -> useCase.execute(new RefreshSessionCommand("session-1"))
		);
		assertEquals(AuthenticationFailedException.AUTHENTICATION_REQUIRED, error.getMessage());
		assertEquals("User is not active", error.detail());
	}
}
