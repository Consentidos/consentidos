package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.RefreshSessionCommand;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthSessionOutcome;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
public class RefreshSessionUseCase {

	private final JwtTokenService jwtTokenService;
	private final RefreshTokenSessionRepository refreshTokenSessionRepository;
	private final AuthUserRepository authUserRepository;

	public RefreshSessionUseCase(
		JwtTokenService jwtTokenService,
		RefreshTokenSessionRepository refreshTokenSessionRepository,
		AuthUserRepository authUserRepository
	) {
		this.jwtTokenService = jwtTokenService;
		this.refreshTokenSessionRepository = refreshTokenSessionRepository;
		this.authUserRepository = authUserRepository;
	}

	/** Rotates the server-side refresh session; browser only gets session cookie meta. */
	public AuthSessionOutcome execute(RefreshSessionCommand command) {
		RefreshTokenSession savedSession = refreshTokenSessionRepository.findActiveBySessionId(command.sessionId())
			.orElseThrow(() -> AuthenticationFailedException.authenticationRequired("Refresh token not found"));

		AuthUser user = authUserRepository.findActiveByUserId(savedSession.userId())
			.orElseThrow(() -> AuthenticationFailedException.authenticationRequired("User is not active"));

		String newRefreshTokenId = UUID.randomUUID().toString();
		JwtTokenService.SignedToken refresh = jwtTokenService.createRefreshToken(
			user,
			savedSession.sessionId(),
			newRefreshTokenId
		);

		RefreshTokenSession nextSession = new RefreshTokenSession(
			newRefreshTokenId,
			user.userId(),
			savedSession.sessionId(),
			refresh.expiresAt(),
			Instant.now(),
			null,
			null
		);

		boolean rotated = refreshTokenSessionRepository.rotateBySessionId(
			command.sessionId(),
			nextSession,
			"rotated"
		);
		if (!rotated) {
			throw AuthenticationFailedException.authenticationRequired("Refresh token already revoked");
		}

		return new AuthSessionOutcome(savedSession.sessionId(), refresh.expiresAt());
	}
}
