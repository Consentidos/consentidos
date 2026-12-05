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
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
public class RefreshSessionUseCase {

	private final JwtTokenService jwtTokenService;
	private final RefreshTokenSessionRepository refreshTokenSessionRepository;
	private final AuthUserRepository authUserRepository;
	private final AuthTokenProperties tokenProperties;

	public RefreshSessionUseCase(
		JwtTokenService jwtTokenService,
		RefreshTokenSessionRepository refreshTokenSessionRepository,
		AuthUserRepository authUserRepository,
		AuthTokenProperties tokenProperties
	) {
		this.jwtTokenService = jwtTokenService;
		this.refreshTokenSessionRepository = refreshTokenSessionRepository;
		this.authUserRepository = authUserRepository;
		this.tokenProperties = tokenProperties;
	}

	/** Rotates the server-side refresh session; browser only gets session cookie meta. */
	public AuthSessionOutcome execute(RefreshSessionCommand command) {
		RefreshTokenSession savedSession = refreshTokenSessionRepository.findActiveBySessionId(command.sessionId())
			.orElseThrow(() -> AuthenticationFailedException.authenticationRequired("Refresh token not found"));

		AuthUser user = authUserRepository.findActiveByUserId(savedSession.userId())
			.orElseThrow(() -> AuthenticationFailedException.authenticationRequired("User is not active"));

		Instant now = Instant.now();
		Instant absoluteDeadline = savedSession.issuedAt()
			.plusSeconds(tokenProperties.getSessionAbsoluteTtlSeconds());
		if (!now.isBefore(absoluteDeadline)) {
			throw AuthenticationFailedException.authenticationRequired("Session absolute lifetime exceeded");
		}

		String newRefreshTokenId = UUID.randomUUID().toString();
		JwtTokenService.SignedToken refresh = jwtTokenService.createRefreshToken(
			user,
			savedSession.sessionId(),
			newRefreshTokenId
		);

		Instant cappedExpiresAt = refresh.expiresAt().isBefore(absoluteDeadline)
			? refresh.expiresAt()
			: absoluteDeadline;

		RefreshTokenSession nextSession = new RefreshTokenSession(
			newRefreshTokenId,
			user.userId(),
			savedSession.sessionId(),
			cappedExpiresAt,
			savedSession.issuedAt(),
			null,
			null
		);

		Instant committedExpiresAt = refreshTokenSessionRepository.rotateBySessionId(
			command.sessionId(),
			nextSession,
			"rotated"
		).orElseThrow(() -> AuthenticationFailedException.authenticationRequired("Refresh token already revoked"));

		return new AuthSessionOutcome(savedSession.sessionId(), committedExpiresAt);
	}
}
