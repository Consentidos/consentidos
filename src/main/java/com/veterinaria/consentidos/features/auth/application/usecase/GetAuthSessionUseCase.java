package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class GetAuthSessionUseCase {

	private final RefreshTokenSessionRepository refreshTokenSessionRepository;

	public GetAuthSessionUseCase(RefreshTokenSessionRepository refreshTokenSessionRepository) {
		this.refreshTokenSessionRepository = refreshTokenSessionRepository;
	}

	public Optional<RefreshTokenSession> execute(String sessionId) {
		if (sessionId == null || sessionId.isBlank()) {
			return Optional.empty();
		}
		return refreshTokenSessionRepository.findActiveBySessionId(sessionId);
	}
}
