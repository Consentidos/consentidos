package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.LoginWithGoogleCommand;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.entity.GoogleIdentity;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptDecision;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptKey;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicies;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthSessionOutcome;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthDependencyUnavailableException;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.domain.exception.LoginTemporarilyBlockedException;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.GoogleIdentityVerifier;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.domain.repository.LoginAttemptRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginWithGoogleUseCaseTest {

    private static final LoginAttemptPolicy ADDRESS_POLICY =
        new LoginAttemptPolicy(20, Duration.ofSeconds(120), Duration.ofSeconds(900));
    private static final LoginAttemptPolicy ACCOUNT_POLICY =
        new LoginAttemptPolicy(3, Duration.ofSeconds(120), Duration.ofSeconds(900));
    private static final LoginAttemptKey ADDRESS = LoginAttemptKey.forAddress("1.1.1.1");
    private static final LoginAttemptKey ACCOUNT = LoginAttemptKey.forAccount("sub-1");
    private static final LoginAttemptDecision ALLOWED = new LoginAttemptDecision.Allowed();
    private static final LoginAttemptDecision BLOCKED = new LoginAttemptDecision.Blocked(Duration.ofSeconds(120));
    private static final LoginWithGoogleCommand COMMAND = new LoginWithGoogleCommand("id-token", "1.1.1.1");

    @Mock
    private GoogleIdentityVerifier googleIdentityVerifier;

    @Mock
    private AuthUserRepository authUserRepository;

    @Mock
    private JwtTokenService jwtTokenService;

    @Mock
    private RefreshTokenSessionRepository refreshTokenSessionRepository;

    @Mock
    private LoginAttemptRepository loginAttemptRepository;

    private LoginWithGoogleUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new LoginWithGoogleUseCase(
            googleIdentityVerifier,
            authUserRepository,
            jwtTokenService,
            refreshTokenSessionRepository,
            loginAttemptRepository,
            new LoginAttemptPolicies(ADDRESS_POLICY, ACCOUNT_POLICY)
        );
    }

    private static GoogleIdentity identity() {
        return new GoogleIdentity("sub-1", "user@mail.com", "User", null, "issuer", "aud");
    }

    @Test
    void executeShouldFailBeforeVerifyingTheTokenWhenTheAddressIsBlocked() {
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(BLOCKED);

        LoginTemporarilyBlockedException ex = assertThrows(LoginTemporarilyBlockedException.class,
            () -> useCase.execute(COMMAND));

        assertEquals(120, ex.retryAfterSeconds());
        verify(googleIdentityVerifier, never()).verifyIdToken(any());
    }

    @Test
    void anInvalidTokenShouldKeepItsReservedAttempt() {
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenThrow(AuthenticationFailedException.invalidCredentials("Invalid Google id_token"));

        assertThrows(AuthenticationFailedException.class, () -> useCase.execute(COMMAND));

        verify(loginAttemptRepository, never()).release(any());
        verify(loginAttemptRepository, never()).clear(any(LoginAttemptKey.class));
    }

    @Test
    void aGoogleOutageShouldReleaseTheAddressAttempt() {
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token"))
            .thenThrow(AuthDependencyUnavailableException.unavailable("Failed to verify Google id_token"));

        assertThrows(AuthDependencyUnavailableException.class, () -> useCase.execute(COMMAND));

        verify(loginAttemptRepository).release(ADDRESS);
        verify(loginAttemptRepository, never()).acquire(eq(ACCOUNT), any());
        verify(loginAttemptRepository, never()).clear(any(LoginAttemptKey.class));
    }

    @Test
    void aGoogleOutageShouldKeepDependencyErrorWhenAddressReleaseAlsoFails() {
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token"))
            .thenThrow(AuthDependencyUnavailableException.unavailable("Failed to verify Google id_token"));
        doThrow(new RedisStoreException("release down")).when(loginAttemptRepository).release(ADDRESS);

        AuthDependencyUnavailableException ex = assertThrows(
            AuthDependencyUnavailableException.class, () -> useCase.execute(COMMAND)
        );

        assertEquals(AuthDependencyUnavailableException.CLIENT_MESSAGE, ex.getMessage());
        verify(loginAttemptRepository).release(ADDRESS);
        verify(loginAttemptRepository, never()).acquire(eq(ACCOUNT), any());
    }

    @Test
    void aSessionStoreOutageShouldReleaseTheAccountAttempt() {
        AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity());
        when(loginAttemptRepository.acquire(ACCOUNT, ACCOUNT_POLICY)).thenReturn(ALLOWED);
        when(authUserRepository.findActiveByGoogleSub("sub-1")).thenReturn(Optional.of(user));
        when(jwtTokenService.createRefreshToken(eq(user), any(String.class), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("refresh", Instant.now().plusSeconds(3600), "r-1"));
        doThrow(new RedisStoreException("down")).when(refreshTokenSessionRepository).save(any());

        AuthDependencyUnavailableException ex = assertThrows(
            AuthDependencyUnavailableException.class, () -> useCase.execute(COMMAND)
        );

        assertEquals(AuthDependencyUnavailableException.CLIENT_MESSAGE, ex.getMessage());
        verify(loginAttemptRepository).release(ACCOUNT);
        verify(loginAttemptRepository, never()).clear(any(LoginAttemptKey.class));
    }

    @Test
    void aSessionStoreOutageShouldKeepDependencyErrorWhenAccountReleaseAlsoFails() {
        AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity());
        when(loginAttemptRepository.acquire(ACCOUNT, ACCOUNT_POLICY)).thenReturn(ALLOWED);
        when(authUserRepository.findActiveByGoogleSub("sub-1")).thenReturn(Optional.of(user));
        when(jwtTokenService.createRefreshToken(eq(user), any(String.class), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("refresh", Instant.now().plusSeconds(3600), "r-1"));
        doThrow(new RedisStoreException("down")).when(refreshTokenSessionRepository).save(any());
        doNothing().when(loginAttemptRepository).release(ADDRESS);
        doThrow(new RedisStoreException("release down")).when(loginAttemptRepository).release(ACCOUNT);

        AuthDependencyUnavailableException ex = assertThrows(
            AuthDependencyUnavailableException.class, () -> useCase.execute(COMMAND)
        );

        assertEquals(AuthDependencyUnavailableException.CLIENT_MESSAGE, ex.getMessage());
        verify(loginAttemptRepository).release(ADDRESS);
        verify(loginAttemptRepository).release(ACCOUNT);
        verify(loginAttemptRepository, never()).clear(any(LoginAttemptKey.class));
    }

    @Test
    void aClearFailureAfterSuccessfulSaveShouldStillReturnTheSession() {
        Instant now = Instant.now();
        AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity());
        when(loginAttemptRepository.acquire(ACCOUNT, ACCOUNT_POLICY)).thenReturn(ALLOWED);
        when(authUserRepository.findActiveByGoogleSub("sub-1")).thenReturn(Optional.of(user));
        when(jwtTokenService.createRefreshToken(eq(user), any(String.class), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("refresh", now.plusSeconds(3600), "r-1"));
        doThrow(new RedisStoreException("clear failed")).when(loginAttemptRepository).clear(ACCOUNT);

        AuthSessionOutcome pair = useCase.execute(COMMAND);

        assertEquals(now.plusSeconds(3600), pair.sessionExpiresAt());
        verify(refreshTokenSessionRepository).save(any());
        verify(loginAttemptRepository, never()).release(ACCOUNT);
    }

    @Test
    void aNonInfrastructureSaveFailureShouldPropagateUnchanged() {
        AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity());
        when(loginAttemptRepository.acquire(ACCOUNT, ACCOUNT_POLICY)).thenReturn(ALLOWED);
        when(authUserRepository.findActiveByGoogleSub("sub-1")).thenReturn(Optional.of(user));
        when(jwtTokenService.createRefreshToken(eq(user), any(String.class), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("refresh", Instant.now().plusSeconds(3600), "r-1"));
        doThrow(new IllegalStateException("bug")).when(refreshTokenSessionRepository).save(any());

        assertThrows(IllegalStateException.class, () -> useCase.execute(COMMAND));

        verify(loginAttemptRepository, never()).release(ACCOUNT);
        verify(loginAttemptRepository, never()).clear(any(LoginAttemptKey.class));
    }

    @Test
    void aNonInfrastructureClearFailureShouldPropagateUnchanged() {
        AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity());
        when(loginAttemptRepository.acquire(ACCOUNT, ACCOUNT_POLICY)).thenReturn(ALLOWED);
        when(authUserRepository.findActiveByGoogleSub("sub-1")).thenReturn(Optional.of(user));
        when(jwtTokenService.createRefreshToken(eq(user), any(String.class), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("refresh", Instant.now().plusSeconds(3600), "r-1"));
        doThrow(new IllegalStateException("clear bug")).when(loginAttemptRepository).clear(ACCOUNT);

        assertThrows(IllegalStateException.class, () -> useCase.execute(COMMAND));

        verify(refreshTokenSessionRepository).save(any());
        verify(loginAttemptRepository, never()).release(ACCOUNT);
    }

    @Test
    void aWrappedRedisCauseOnSaveShouldMapToDependencyUnavailable() {
        AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity());
        when(loginAttemptRepository.acquire(ACCOUNT, ACCOUNT_POLICY)).thenReturn(ALLOWED);
        when(authUserRepository.findActiveByGoogleSub("sub-1")).thenReturn(Optional.of(user));
        when(jwtTokenService.createRefreshToken(eq(user), any(String.class), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("refresh", Instant.now().plusSeconds(3600), "r-1"));
        doThrow(new RuntimeException("wrap", new RedisStoreException("down")))
            .when(refreshTokenSessionRepository).save(any());

        assertThrows(AuthDependencyUnavailableException.class, () -> useCase.execute(COMMAND));
        verify(loginAttemptRepository).release(ACCOUNT);
    }

    @Test
    void aValidTokenShouldGiveBackTheAddressAttemptBeforeCountingTheAccount() {
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity());
        when(loginAttemptRepository.acquire(ACCOUNT, ACCOUNT_POLICY)).thenReturn(ALLOWED);
        when(authUserRepository.findActiveByGoogleSub("sub-1")).thenReturn(Optional.empty());
        when(authUserRepository.findActiveByEmail("user@mail.com")).thenReturn(Optional.empty());

        assertThrows(AuthenticationFailedException.class, () -> useCase.execute(COMMAND));

        InOrder order = inOrder(loginAttemptRepository);
        order.verify(loginAttemptRepository).acquire(ADDRESS, ADDRESS_POLICY);
        order.verify(loginAttemptRepository).release(ADDRESS);
        order.verify(loginAttemptRepository).acquire(ACCOUNT, ACCOUNT_POLICY);
    }

    @Test
    void executeShouldFailWhenTheAccountIsBlocked() {
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity());
        when(loginAttemptRepository.acquire(ACCOUNT, ACCOUNT_POLICY)).thenReturn(BLOCKED);

        assertThrows(LoginTemporarilyBlockedException.class, () -> useCase.execute(COMMAND));

        verify(authUserRepository, never()).findActiveByGoogleSub(any());
        verify(authUserRepository, never()).findActiveByEmail(any());
    }

    @Test
    void anAccountWithoutAnActiveUserShouldFailAndKeepItsReservedAttempt() {
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity());
        when(loginAttemptRepository.acquire(ACCOUNT, ACCOUNT_POLICY)).thenReturn(ALLOWED);
        when(authUserRepository.findActiveByGoogleSub("sub-1")).thenReturn(Optional.empty());
        when(authUserRepository.findActiveByEmail("user@mail.com")).thenReturn(Optional.empty());

        AuthenticationFailedException ex = assertThrows(AuthenticationFailedException.class, () -> useCase.execute(COMMAND));

        assertEquals("Invalid login credentials", ex.getMessage());
        verify(loginAttemptRepository, never()).release(ACCOUNT);
        verify(loginAttemptRepository, never()).clear(any(LoginAttemptKey.class));
        verify(authUserRepository, never()).bindGoogleSub(any(), any());
    }

    @Test
    void executeShouldIssueTokensAndClearOnlyTheAccountCounter() {
        Instant now = Instant.now();
        AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity());
        when(loginAttemptRepository.acquire(ACCOUNT, ACCOUNT_POLICY)).thenReturn(ALLOWED);
        when(authUserRepository.findActiveByGoogleSub("sub-1")).thenReturn(Optional.of(user));
        when(jwtTokenService.createRefreshToken(eq(user), any(String.class), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("refresh", now.plusSeconds(3600), "r-1"));

        AuthSessionOutcome pair = useCase.execute(COMMAND);

        assertEquals(now.plusSeconds(3600), pair.sessionExpiresAt());
        verify(refreshTokenSessionRepository).save(any());
        verify(refreshTokenSessionRepository, never()).revokeByUserId(any(), any());
        verify(authUserRepository, never()).findActiveByEmail(any());
        verify(authUserRepository, never()).bindGoogleSub(any(), any());
        InOrder order = inOrder(loginAttemptRepository);
        order.verify(loginAttemptRepository).acquire(ADDRESS, ADDRESS_POLICY);
        order.verify(loginAttemptRepository).release(ADDRESS);
        order.verify(loginAttemptRepository).acquire(ACCOUNT, ACCOUNT_POLICY);
        order.verify(loginAttemptRepository).clear(ACCOUNT);
        verifyNoMoreInteractions(loginAttemptRepository);
    }

    @Test
    void anEmailOnlyUserShouldBindGoogleSubOnFirstLogin() {
        Instant now = Instant.now();
        AuthUser unbound = new AuthUser("user-1", null, "user@mail.com", "User", true);
        AuthUser bound = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity());
        when(loginAttemptRepository.acquire(ACCOUNT, ACCOUNT_POLICY)).thenReturn(ALLOWED);
        when(authUserRepository.findActiveByGoogleSub("sub-1")).thenReturn(Optional.empty());
        when(authUserRepository.findActiveByEmail("user@mail.com")).thenReturn(Optional.of(unbound));
        when(authUserRepository.bindGoogleSub("user-1", "sub-1")).thenReturn(bound);
        when(jwtTokenService.createRefreshToken(eq(bound), any(String.class), any(String.class)))
            .thenReturn(new JwtTokenService.SignedToken("refresh", now.plusSeconds(3600), "r-1"));

        AuthSessionOutcome pair = useCase.execute(COMMAND);

        assertEquals(now.plusSeconds(3600), pair.sessionExpiresAt());
        verify(authUserRepository).bindGoogleSub("user-1", "sub-1");
        verify(refreshTokenSessionRepository).save(any());
        verify(loginAttemptRepository).clear(ACCOUNT);
    }

    @Test
    void anEmailUserBoundToAnotherGoogleSubShouldFail() {
        AuthUser other = new AuthUser("user-1", "other-sub", "user@mail.com", "User", true);
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(ALLOWED);
        when(googleIdentityVerifier.verifyIdToken("id-token")).thenReturn(identity());
        when(loginAttemptRepository.acquire(ACCOUNT, ACCOUNT_POLICY)).thenReturn(ALLOWED);
        when(authUserRepository.findActiveByGoogleSub("sub-1")).thenReturn(Optional.empty());
        when(authUserRepository.findActiveByEmail("user@mail.com")).thenReturn(Optional.of(other));

        AuthenticationFailedException ex = assertThrows(AuthenticationFailedException.class, () -> useCase.execute(COMMAND));

        assertEquals("Invalid login credentials", ex.getMessage());
        verify(authUserRepository, never()).bindGoogleSub(any(), any());
        verify(loginAttemptRepository, never()).clear(any(LoginAttemptKey.class));
    }

    @Test
    void theLimitShouldNotDependOnAnythingTheClientDeclaresBesidesItsAddress() {
        // The command has no device id or user agent: two calls from one address share one key.
        when(loginAttemptRepository.acquire(ADDRESS, ADDRESS_POLICY)).thenReturn(BLOCKED);

        assertThrows(LoginTemporarilyBlockedException.class,
            () -> useCase.execute(new LoginWithGoogleCommand("first-token", "1.1.1.1")));
        assertThrows(LoginTemporarilyBlockedException.class,
            () -> useCase.execute(new LoginWithGoogleCommand("second-token", "1.1.1.1")));

        verify(loginAttemptRepository, times(2)).acquire(ADDRESS, ADDRESS_POLICY);
    }

    /** Name contains "Redis" so production infrastructure detection treats it as a store outage. */
    private static final class RedisStoreException extends RuntimeException {
        private RedisStoreException(String message) {
            super(message);
        }
    }
}
