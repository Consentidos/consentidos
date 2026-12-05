package com.veterinaria.consentidos.features.auth.application.usecase;

import com.veterinaria.consentidos.features.auth.application.command.LoginWithGoogleCommand;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.entity.GoogleIdentity;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptDecision;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptKey;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicies;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.domain.exception.LoginTemporarilyBlockedException;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.GoogleIdentityVerifier;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.domain.repository.LoginAttemptRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The login against a real attempt store: what a success does, and does not, erase. */
class LoginWithGoogleUseCaseAttemptLimitTest {

	private static final String IP = "203.0.113.7";

	private final GoogleIdentityVerifier verifier = mock(GoogleIdentityVerifier.class);
	private final AuthUserRepository users = mock(AuthUserRepository.class);
	private final JwtTokenService tokens = mock(JwtTokenService.class);
	private LoginWithGoogleUseCase useCase;

	@BeforeEach
	void setUp() {
		LoginAttemptPolicy address = new LoginAttemptPolicy(3, Duration.ofSeconds(120), Duration.ofSeconds(900));
		LoginAttemptPolicy account = new LoginAttemptPolicy(3, Duration.ofSeconds(120), Duration.ofSeconds(900));
		useCase = new LoginWithGoogleUseCase(
			verifier,
			users,
			tokens,
			mock(RefreshTokenSessionRepository.class),
			new FakeLoginAttemptRepository(),
			new LoginAttemptPolicies(address, account)
		);
		when(verifier.verifyIdToken("bad")).thenThrow(AuthenticationFailedException.invalidCredentials("Invalid Google id_token"));
		when(verifier.verifyIdToken("good")).thenReturn(
			new GoogleIdentity("sub-1", "user@mail.com", "User", null, "issuer", "aud"));
		AuthUser user = new AuthUser("user-1", "sub-1", "user@mail.com", "User", true);
		when(users.findActiveByGoogleSub("sub-1")).thenReturn(Optional.of(user));
		when(tokens.createRefreshToken(eq(user), any(String.class), any(String.class)))
			.thenReturn(new JwtTokenService.SignedToken("refresh", Instant.now().plusSeconds(3600), "r-1"));
	}

	private void login(String idToken) {
		useCase.execute(new LoginWithGoogleCommand(idToken, IP));
	}

	@Test
	void aSuccessfulLoginShouldNotEraseTheFailuresCountedForItsAddress() {
		assertThrows(AuthenticationFailedException.class, () -> login("bad"));
		assertThrows(AuthenticationFailedException.class, () -> login("bad"));

		login("good");

		assertThrows(AuthenticationFailedException.class, () -> login("bad"));
		assertThrows(LoginTemporarilyBlockedException.class, () -> login("good"));
	}

	@Test
	void anAddressBlockShouldHoldWhateverTokenTheAttemptCarries() {
		for (int i = 0; i < 3; i++) {
			assertThrows(AuthenticationFailedException.class, () -> login("bad"));
		}

		assertThrows(LoginTemporarilyBlockedException.class, () -> login("good"));
		assertThrows(LoginTemporarilyBlockedException.class, () -> login("bad"));
	}

	/** Test-only; production always uses {@code RedisLoginAttemptRepositoryAdapter}. */
	private static final class FakeLoginAttemptRepository implements LoginAttemptRepository {
		private record Counter(int attempts, Instant expiresAt, boolean blocked) {
			boolean isExpired(Instant now) {
				return !expiresAt.isAfter(now);
			}
		}

		private final ConcurrentMap<String, Counter> counters = new ConcurrentHashMap<>();

		@Override
		public LoginAttemptDecision acquire(LoginAttemptKey key, LoginAttemptPolicy policy) {
			Instant now = Instant.now();
			Counter counter = counters.compute(key.value(), (ignored, current) -> next(current, now, policy));
			return counter.blocked()
				? new LoginAttemptDecision.Blocked(Duration.between(now, counter.expiresAt()))
				: new LoginAttemptDecision.Allowed();
		}

		private static Counter next(Counter stored, Instant now, LoginAttemptPolicy policy) {
			Counter current = stored == null || stored.isExpired(now) ? null : stored;
			if (current == null) {
				return new Counter(1, now.plus(policy.window()), false);
			}
			if (current.blocked()) {
				return current;
			}
			if (current.attempts() >= policy.maxAttempts()) {
				return new Counter(current.attempts(), now.plus(policy.lockout()), true);
			}
			return new Counter(current.attempts() + 1, current.expiresAt(), false);
		}

		@Override
		public void release(LoginAttemptKey key) {
			Instant now = Instant.now();
			counters.computeIfPresent(key.value(), (ignored, current) -> {
				if (current.isExpired(now) || current.blocked()) {
					return current.isExpired(now) ? null : current;
				}
				return current.attempts() <= 1
					? null
					: new Counter(current.attempts() - 1, current.expiresAt(), false);
			});
		}

		@Override
		public void clear(LoginAttemptKey key) {
			counters.remove(key.value());
		}
	}
}
