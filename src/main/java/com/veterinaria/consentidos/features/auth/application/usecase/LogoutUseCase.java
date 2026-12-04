package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.LogoutCommand;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.springframework.stereotype.Service;

@Service
public class LogoutUseCase {

	private final RefreshTokenSessionRepository refreshTokenSessionRepository;

	public LogoutUseCase(RefreshTokenSessionRepository refreshTokenSessionRepository) {
		this.refreshTokenSessionRepository = refreshTokenSessionRepository;
	}

	/**
	 * Idempotent: missing or already-inactive session is a no-op success for the HTTP layer.
	 * Revokes by logical sessionId so a concurrent refresh rotation cannot leave a replacement active.
	 */
	public void execute(LogoutCommand command) {
		if (command.sessionId() == null || command.sessionId().isBlank()) {
			return;
		}
		refreshTokenSessionRepository.revokeBySessionId(command.sessionId(), "logout");
	}
}
