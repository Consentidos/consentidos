package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.LogoutCommand;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class LogoutUseCaseTest {

	@Mock
	private RefreshTokenSessionRepository refreshTokenSessionRepository;

	@InjectMocks
	private LogoutUseCase useCase;

	@Test
	void executeShouldRevokeBySessionIdWhenSessionIdPresent() {
		useCase.execute(new LogoutCommand("session-1"));

		verify(refreshTokenSessionRepository).revokeBySessionId("session-1", "logout");
	}

	@Test
	void executeShouldNoOpWhenSessionIdBlank() {
		useCase.execute(new LogoutCommand(null));
		useCase.execute(new LogoutCommand("  "));

		verify(refreshTokenSessionRepository, never()).revokeBySessionId(
			org.mockito.ArgumentMatchers.anyString(),
			org.mockito.ArgumentMatchers.anyString()
		);
	}
}
