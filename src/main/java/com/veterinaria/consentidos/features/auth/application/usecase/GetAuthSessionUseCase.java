package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthDependencyUnavailableException;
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
		try {
			return refreshTokenSessionRepository.findActiveBySessionId(sessionId)
				.filter(session -> authUserRepository.findActiveByUserId(session.userId()).isPresent());
		} catch (RuntimeException ex) {
			if (isInfrastructureFailure(ex)) {
				throw AuthDependencyUnavailableException.unavailable("Session lookup unavailable", ex);
			}
			throw ex;
		}
	}

	private static boolean isInfrastructureFailure(Throwable ex) {
		for (Throwable current = ex; current != null; current = current.getCause()) {
			String name = current.getClass().getName();
			if (name.startsWith("io.lettuce.")
				|| name.contains("Redis")
				|| name.startsWith("org.springframework.dao.")
				|| name.startsWith("org.hibernate.")
				|| name.startsWith("jakarta.persistence.")
				|| name.startsWith("java.sql.")) {
				return true;
			}
		}
		return false;
	}
}
