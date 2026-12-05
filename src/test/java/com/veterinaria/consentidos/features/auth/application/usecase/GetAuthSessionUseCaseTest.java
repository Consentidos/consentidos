package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthDependencyUnavailableException;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetAuthSessionUseCaseTest {

	@Mock
	private RefreshTokenSessionRepository refreshTokenSessionRepository =
		mock(RefreshTokenSessionRepository.class);

	@Mock
	private AuthUserRepository authUserRepository = mock(AuthUserRepository.class);

	@InjectMocks
	private GetAuthSessionUseCase useCase;

	@Test
	void should_returnEmpty_when_sessionIdIsNull() {
		assertTrue(useCase.execute(null).isEmpty());
		verify(refreshTokenSessionRepository, never()).findActiveBySessionId(anyString());
		verify(authUserRepository, never()).findActiveByUserId(anyString());
	}

	@Test
	void should_returnEmpty_when_sessionIdIsBlank() {
		assertTrue(useCase.execute("  ").isEmpty());
		verify(refreshTokenSessionRepository, never()).findActiveBySessionId(anyString());
		verify(authUserRepository, never()).findActiveByUserId(anyString());
	}

	@Test
	void should_returnActiveSession_when_repositoryFindsIt() {
		RefreshTokenSession session = new RefreshTokenSession(
			"token-1", "user-1", "session-1", Instant.parse("2026-12-08T23:16:21Z"), Instant.now(), null, null
		);
		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(session));
		when(authUserRepository.findActiveByUserId("user-1"))
			.thenReturn(Optional.of(new AuthUser("user-1", "sub", "user@example.com", "User", true)));

		assertEquals(Optional.of(session), useCase.execute("session-1"));
	}

	@Test
	void should_returnEmpty_when_sessionIsUnknown() {
		when(refreshTokenSessionRepository.findActiveBySessionId("missing")).thenReturn(Optional.empty());

		assertTrue(useCase.execute("missing").isEmpty());
		verify(authUserRepository, never()).findActiveByUserId(anyString());
	}

	@Test
	void should_returnEmpty_when_userIsInactiveOrMissing() {
		RefreshTokenSession session = new RefreshTokenSession(
			"token-1", "user-1", "session-1", Instant.now().plusSeconds(60), Instant.now(), null, null
		);
		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(session));
		when(authUserRepository.findActiveByUserId("user-1")).thenReturn(Optional.empty());

		assertTrue(useCase.execute("session-1").isEmpty());
		verify(authUserRepository).findActiveByUserId("user-1");
	}

	@Test
	void should_propagateNonInfrastructureUserRepositoryFailure() {
		RefreshTokenSession session = new RefreshTokenSession(
			"token-1", "user-1", "session-1", Instant.now().plusSeconds(60), Instant.now(), null, null
		);
		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(session));
		when(authUserRepository.findActiveByUserId("user-1")).thenThrow(new IllegalStateException("bug"));

		assertThrows(IllegalStateException.class, () -> useCase.execute("session-1"));
	}

	@Test
	void should_mapRedisLookupFailureToDependencyUnavailable() {
		when(refreshTokenSessionRepository.findActiveBySessionId("session-1"))
			.thenThrow(new RedisLookupException("down"));

		AuthDependencyUnavailableException ex = assertThrows(
			AuthDependencyUnavailableException.class, () -> useCase.execute("session-1")
		);

		assertEquals(AuthDependencyUnavailableException.CLIENT_MESSAGE, ex.getMessage());
		assertEquals("Session lookup unavailable", ex.detail());
		verify(authUserRepository, never()).findActiveByUserId(anyString());
	}

	/** Name contains "Redis" so infrastructure detection treats it as a store outage. */
	private static final class RedisLookupException extends RuntimeException {
		private RedisLookupException(String message) {
			super(message);
		}
	}
}
