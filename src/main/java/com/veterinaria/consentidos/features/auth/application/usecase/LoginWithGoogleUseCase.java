package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.LoginWithGoogleCommand;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.entity.GoogleIdentity;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptDecision;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptKey;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicies;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.entity.TokenPair;
import com.veterinaria.consentidos.features.auth.domain.exception.LoginTemporarilyBlockedException;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.GoogleIdentityVerifier;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.domain.repository.LoginAttemptRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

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
    // simultaneous requests is counted before any of them is processed.
    public TokenPair execute(LoginWithGoogleCommand command) {
        LoginAttemptKey address = LoginAttemptKey.forAddress(command.clientIp());
        reserve(address, loginAttemptPolicies.address());

        GoogleIdentity identity = googleIdentityVerifier.verifyIdToken(command.idToken());
        // A token Google signed is not a failure of the address.
        loginAttemptRepository.release(address);

        LoginAttemptKey account = LoginAttemptKey.forAccount(identity.sub());
        reserve(account, loginAttemptPolicies.account());

        AuthUser user = authUserRepository.findActiveByGoogleSub(identity.sub())
            .orElseThrow(() -> new SecurityException("Invalid login credentials"));

        refreshTokenSessionRepository.revokeByUserId(user.userId(), "single_session_replaced");

        String sessionId = UUID.randomUUID().toString();
        String refreshTokenId = UUID.randomUUID().toString();

        JwtTokenService.SignedToken access = jwtTokenService.createAccessToken(user, sessionId);
        JwtTokenService.SignedToken refresh = jwtTokenService.createRefreshToken(user, sessionId, refreshTokenId);

        refreshTokenSessionRepository.save(new RefreshTokenSession(
            refreshTokenId,
            user.userId(),
            sessionId,
            refresh.expiresAt(),
            Instant.now(),
            null,
            null
        ));

        loginAttemptRepository.clear(account);

        return new TokenPair(
            access.token(),
            refresh.token(),
            access.expiresAt(),
            refresh.expiresAt(),
            "Bearer",
            sessionId
        );
    }

    private void reserve(LoginAttemptKey key, LoginAttemptPolicy policy) {
        if (loginAttemptRepository.acquire(key, policy) instanceof LoginAttemptDecision.Blocked blocked) {
            throw new LoginTemporarilyBlockedException(blocked.retryAfter());
        }
    }
}
