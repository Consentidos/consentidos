package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class GetAuthSessionUseCase {

	private final RefreshTokenSessionRepository refreshTokenSessionRepository;
	private final AuthUserRepository authUserRepository;

	public GetAuthSessionUseCase(
		RefreshTokenSessionRepository refreshTokenSessionRepository,
		AuthUserRepository authUserRepository
	) {
		this.refreshTokenSessionRepository = refreshTokenSessionRepository;
		this.authUserRepository = authUserRepository;
	}

	public Optional<RefreshTokenSession> execute(String sessionId) {
		if (sessionId == null || sessionId.isBlank()) {
			return Optional.empty();
		}
		return refreshTokenSessionRepository.findActiveBySessionId(sessionId)
			.filter(session -> authUserRepository.findActiveByUserId(session.userId()).isPresent());
	}
}
