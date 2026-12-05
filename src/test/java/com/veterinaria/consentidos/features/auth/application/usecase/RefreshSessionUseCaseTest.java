package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.RefreshSessionCommand;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthSessionOutcome;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthTokenProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshSessionUseCaseTest {

	private static final long ABSOLUTE_TTL_SECONDS = 7_200L;

	@Mock
	private JwtTokenService jwtTokenService;

	@Mock
	private RefreshTokenSessionRepository refreshTokenSessionRepository;

	@Mock
	private AuthUserRepository authUserRepository;

	private RefreshSessionUseCase useCase;

	@BeforeEach
	void setUp() {
		useCase = new RefreshSessionUseCase(
			jwtTokenService,
			refreshTokenSessionRepository,
			authUserRepository,
			tokenProperties()
		);
	}

	@Test
	void executeShouldRotateBySessionIdPreserveIssuedAtAndReturnSessionOutcome() {
		Instant issuedAt = Instant.now().minusSeconds(60);
		Instant slidingExpiry = Instant.now().plusSeconds(3_600);
		RefreshTokenSession saved = new RefreshTokenSession(
			"token-old", "user-1", "session-1", issuedAt.plusSeconds(300), issuedAt, null, null
		);
		AuthUser user = new AuthUser("user-1", "google-sub", "user@mail.com", "User", true);

		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(saved));
		when(authUserRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));
		when(jwtTokenService.createRefreshToken(eq(user), eq("session-1"), any(String.class)))
			.thenReturn(new JwtTokenService.SignedToken("refresh-new", slidingExpiry, "refresh-id"));
		when(refreshTokenSessionRepository.rotateBySessionId(eq("session-1"), any(RefreshTokenSession.class), eq("rotated")))
			.thenReturn(Optional.of(slidingExpiry));

		AuthSessionOutcome result = useCase.execute(new RefreshSessionCommand("session-1"));

		assertEquals("session-1", result.sessionId());
		assertEquals(slidingExpiry, result.sessionExpiresAt());

		ArgumentCaptor<RefreshTokenSession> captor = ArgumentCaptor.forClass(RefreshTokenSession.class);
		verify(refreshTokenSessionRepository).rotateBySessionId(eq("session-1"), captor.capture(), eq("rotated"));
		assertEquals(issuedAt, captor.getValue().issuedAt());
		assertEquals(slidingExpiry, captor.getValue().expiresAt());
	}

	@Test
	void executeShouldCapExpiryAtAbsoluteDeadline() {
		Instant issuedAt = Instant.now().minusSeconds(6_000);
		Instant absoluteDeadline = issuedAt.plusSeconds(ABSOLUTE_TTL_SECONDS);
		Instant slidingPastAbsolute = absoluteDeadline.plusSeconds(3_600);
		RefreshTokenSession saved = new RefreshTokenSession(
			"token-old", "user-1", "session-1", absoluteDeadline.minusSeconds(60), issuedAt, null, null
		);
		AuthUser user = new AuthUser("user-1", "google-sub", "user@mail.com", "User", true);

		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(saved));
		when(authUserRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));
		when(jwtTokenService.createRefreshToken(eq(user), eq("session-1"), any(String.class)))
			.thenReturn(new JwtTokenService.SignedToken("refresh-new", slidingPastAbsolute, "refresh-id"));
		when(refreshTokenSessionRepository.rotateBySessionId(eq("session-1"), any(RefreshTokenSession.class), eq("rotated")))
			.thenReturn(Optional.of(absoluteDeadline));

		AuthSessionOutcome result = useCase.execute(new RefreshSessionCommand("session-1"));

		assertEquals(absoluteDeadline, result.sessionExpiresAt());
		ArgumentCaptor<RefreshTokenSession> captor = ArgumentCaptor.forClass(RefreshTokenSession.class);
		verify(refreshTokenSessionRepository).rotateBySessionId(eq("session-1"), captor.capture(), eq("rotated"));
		assertEquals(issuedAt, captor.getValue().issuedAt());
		assertEquals(absoluteDeadline, captor.getValue().expiresAt());
	}

	@Test
	void executeShouldFailWhenAbsoluteLifetimeExceeded() {
		Instant issuedAt = Instant.now().minusSeconds(ABSOLUTE_TTL_SECONDS + 10);
		RefreshTokenSession saved = new RefreshTokenSession(
			"token-old", "user-1", "session-1", Instant.now().plusSeconds(60), issuedAt, null, null
		);
		AuthUser user = new AuthUser("user-1", "google-sub", "user@mail.com", "User", true);

		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(saved));
		when(authUserRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));

		AuthenticationFailedException error = assertThrows(
			AuthenticationFailedException.class, () -> useCase.execute(new RefreshSessionCommand("session-1"))
		);

		assertEquals(AuthenticationFailedException.AUTHENTICATION_REQUIRED, error.getMessage());
		assertEquals("Session absolute lifetime exceeded", error.detail());
		verify(jwtTokenService, never()).createRefreshToken(any(), any(), any());
		verify(refreshTokenSessionRepository, never()).rotateBySessionId(any(), any(), any());
	}

	@Test
	void executeShouldFailWhenRotationLosesRace() {
		Instant issuedAt = Instant.now().minusSeconds(60);
		RefreshTokenSession saved = new RefreshTokenSession(
			"token-old", "user-1", "session-1", issuedAt.plusSeconds(300), issuedAt, null, null
		);
		AuthUser user = new AuthUser("user-1", "google-sub", "user@mail.com", "User", true);

		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(saved));
		when(authUserRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));
		when(jwtTokenService.createRefreshToken(eq(user), eq("session-1"), any(String.class)))
			.thenReturn(new JwtTokenService.SignedToken("refresh-new", Instant.now().plusSeconds(3600), "refresh-id"));
		when(refreshTokenSessionRepository.rotateBySessionId(eq("session-1"), any(RefreshTokenSession.class), eq("rotated")))
			.thenReturn(Optional.empty());

		assertThrows(AuthenticationFailedException.class, () -> useCase.execute(new RefreshSessionCommand("session-1")));
	}

	@Test
	void executeShouldReturnCommittedExpiryFromRotateWhenMonotonicClampApplies() {
		Instant issuedAt = Instant.now().minusSeconds(60);
		Instant slidingExpiry = Instant.now().plusSeconds(3_600);
		Instant committedExpiry = slidingExpiry.plusSeconds(120);
		RefreshTokenSession saved = new RefreshTokenSession(
			"token-old", "user-1", "session-1", issuedAt.plusSeconds(300), issuedAt, null, null
		);
		AuthUser user = new AuthUser("user-1", "google-sub", "user@mail.com", "User", true);

		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(saved));
		when(authUserRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));
		when(jwtTokenService.createRefreshToken(eq(user), eq("session-1"), any(String.class)))
			.thenReturn(new JwtTokenService.SignedToken("refresh-new", slidingExpiry, "refresh-id"));
		when(refreshTokenSessionRepository.rotateBySessionId(eq("session-1"), any(RefreshTokenSession.class), eq("rotated")))
			.thenReturn(Optional.of(committedExpiry));

		AuthSessionOutcome result = useCase.execute(new RefreshSessionCommand("session-1"));

		assertEquals(committedExpiry, result.sessionExpiresAt());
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

	private static AuthTokenProperties tokenProperties() {
		return new AuthTokenProperties(
			"consentidos-auth",
			"consentidos-web",
			900L,
			3_600L,
				RefreshSessionUseCaseTest.ABSOLUTE_TTL_SECONDS,
			"",
			""
		);
	}
}
