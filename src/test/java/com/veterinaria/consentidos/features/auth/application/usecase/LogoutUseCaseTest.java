package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.LogoutCommand;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LogoutUseCaseTest {

	@Mock
	private RefreshTokenSessionRepository refreshTokenSessionRepository;

	@InjectMocks
	private LogoutUseCase useCase;

	@Test
	void executeShouldRevokeSessionWhenSessionIdIsActive() {
		when(refreshTokenSessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(
			new RefreshTokenSession("token-1", "user-1", "session-1", Instant.now().plusSeconds(600), Instant.now(), null, null)
		));

		useCase.execute(new LogoutCommand("session-1"));

		verify(refreshTokenSessionRepository).revoke("token-1", "logout");
	}

	@Test
	void executeShouldNoOpWhenSessionMissingOrBlank() {
		when(refreshTokenSessionRepository.findActiveBySessionId("missing")).thenReturn(Optional.empty());

		useCase.execute(new LogoutCommand("missing"));
		useCase.execute(new LogoutCommand(null));
		useCase.execute(new LogoutCommand("  "));

		verify(refreshTokenSessionRepository, never()).revoke(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
	}
}
