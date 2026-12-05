package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.LoginWithGoogleCommand;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.entity.GoogleIdentity;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptDecision;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptKey;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicies;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthSessionOutcome;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthDependencyUnavailableException;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.domain.exception.LoginTemporarilyBlockedException;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.GoogleIdentityVerifier;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.domain.repository.LoginAttemptRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
public class LoginWithGoogleUseCase {

    private final GoogleIdentityVerifier googleIdentityVerifier;
	private final AuthUserRepository authUserRepository;
	private final JwtTokenService jwtTokenService;
	private final RefreshTokenSessionRepository refreshTokenSessionRepository;
	private final LoginAttemptRepository loginAttemptRepository;
	private final LoginAttemptPolicies loginAttemptPolicies;

	public LoginWithGoogleUseCase(
		GoogleIdentityVerifier googleIdentityVerifier,
		AuthUserRepository authUserRepository,
		JwtTokenService jwtTokenService,
		RefreshTokenSessionRepository refreshTokenSessionRepository,
		LoginAttemptRepository loginAttemptRepository,
		LoginAttemptPolicies loginAttemptPolicies
	) {
		this.googleIdentityVerifier = googleIdentityVerifier;
		this.authUserRepository = authUserRepository;
		this.jwtTokenService = jwtTokenService;
		this.refreshTokenSessionRepository = refreshTokenSessionRepository;
		this.loginAttemptRepository = loginAttemptRepository;
		this.loginAttemptPolicies = loginAttemptPolicies;
	}

	// Each step that can fail reserves an attempt first and keeps it when it fails, so a burst of
	// simultaneous requests is counted before any of them is processed. Dependency outages release
	// the reservation so Google/Redis downtime does not lock out shared clinic addresses.
	public AuthSessionOutcome execute(LoginWithGoogleCommand command) {
		LoginAttemptKey address = LoginAttemptKey.forAddress(command.clientIp());
		reserve(address, loginAttemptPolicies.address());

		GoogleIdentity identity;
		try {
			identity = googleIdentityVerifier.verifyIdToken(command.idToken());
		} catch (AuthDependencyUnavailableException ex) {
			releaseAttemptBestEffort(address);
			throw ex;
		}
		// A token Google signed is not a failure of the address.
		loginAttemptRepository.release(address);

		LoginAttemptKey account = LoginAttemptKey.forAccount(identity.sub());
		reserve(account, loginAttemptPolicies.account());

		try {
			AuthUser user = resolveUser(identity);

			String sessionId = UUID.randomUUID().toString();
			String refreshTokenId = UUID.randomUUID().toString();
			// Opaque refresh id + TTL only (no JWT leaves the server; cookie is the browser credential).
			JwtTokenService.SignedToken refresh = jwtTokenService.createRefreshToken(user, sessionId, refreshTokenId);

			persistSession(new RefreshTokenSession(
				refreshTokenId,
				user.userId(),
				sessionId,
				refresh.expiresAt(),
				Instant.now(),
				null,
				null
			));

			clearAccountAttemptsBestEffort(account);

			return new AuthSessionOutcome(sessionId, refresh.expiresAt());
		} catch (AuthDependencyUnavailableException ex) {
			releaseAttemptBestEffort(account);
			throw ex;
		}
	}

	private AuthUser resolveUser(GoogleIdentity identity) {
		return authUserRepository.findActiveByGoogleSub(identity.sub())
			.orElseGet(() -> resolveByVerifiedEmail(identity));
	}

	private AuthUser resolveByVerifiedEmail(GoogleIdentity identity) {
		AuthUser user = authUserRepository.findActiveByEmail(identity.email())
			.orElseThrow(AuthenticationFailedException::invalidCredentials);

		if (user.googleSub() == null) {
			return authUserRepository.bindGoogleSub(user.userId(), identity.sub());
		}
		if (user.googleSub().equals(identity.sub())) {
			return user;
		}
		throw AuthenticationFailedException.invalidCredentials();
	}

	private void reserve(LoginAttemptKey key, LoginAttemptPolicy policy) {
		if (loginAttemptRepository.acquire(key, policy) instanceof LoginAttemptDecision.Blocked blocked) {
			throw new LoginTemporarilyBlockedException(blocked.retryAfter());
		}
	}

	private void persistSession(RefreshTokenSession session) {
		try {
			// save() atomically replaces any previous active session for this user (single-session).
			refreshTokenSessionRepository.save(session);
		} catch (RuntimeException ex) {
			if (isInfrastructureFailure(ex)) {
				throw AuthDependencyUnavailableException.unavailable("Session store unavailable", ex);
			}
			throw ex;
		}
	}

	private void clearAccountAttemptsBestEffort(LoginAttemptKey account) {
		try {
			loginAttemptRepository.clear(account);
		} catch (RuntimeException ex) {
			if (isInfrastructureFailure(ex)) {
				log.warn("Failed to clear login attempts after session save: {}", ex.toString());
				return;
			}
			throw ex;
		}
	}

	/** Prefer the original dependency 503 over a secondary Redis failure during attempt cleanup. */
	private void releaseAttemptBestEffort(LoginAttemptKey key) {
		try {
			loginAttemptRepository.release(key);
		} catch (RuntimeException cleanup) {
			if (isInfrastructureFailure(cleanup)) {
				log.warn("Failed to release login attempt after dependency outage: {}", cleanup.toString());
				return;
			}
			throw cleanup;
		}
	}

	private static boolean isInfrastructureFailure(Throwable ex) {
		for (Throwable current = ex; current != null; current = current.getCause()) {
			String name = current.getClass().getName();
			if (name.startsWith("io.lettuce.") || name.contains("Redis")) {
				return true;
			}
		}
		return false;
	}
}
