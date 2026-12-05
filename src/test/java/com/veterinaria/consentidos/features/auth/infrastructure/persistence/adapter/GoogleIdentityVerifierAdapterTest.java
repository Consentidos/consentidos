package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.veterinaria.consentidos.features.auth.domain.entity.GoogleIdentity;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthDependencyUnavailableException;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.infrastructure.config.GoogleAuthProperties;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.security.GeneralSecurityException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GoogleIdentityVerifierAdapterTest {

	private final GoogleIdentityVerifierAdapter adapter = new GoogleIdentityVerifierAdapter(
		new GoogleAuthProperties(List.of("client-1"), List.of("gmail.com"))
	);

	private static GoogleIdToken.Payload payload(String email, Boolean emailVerified) {
		GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
		payload.setSubject("sub-1");
		payload.setEmail(email);
		payload.setEmailVerified(emailVerified);
		payload.setIssuer("https://accounts.google.com");
		payload.setAudience("client-1");
		payload.set("name", "User");
		return payload;
	}

	@Test
	void shouldBuildTheIdentityOfAVerifiedAllowedAccount() {
		GoogleIdentity identity = adapter.toIdentity(payload("user@gmail.com", true));

		assertEquals("sub-1", identity.sub());
		assertEquals("user@gmail.com", identity.email());
		assertEquals("User", identity.name());
		assertEquals("client-1", identity.audience());
	}

	@Test
	void shouldRejectAnUnverifiedEmail() {
		AuthenticationFailedException error = assertThrows(
			AuthenticationFailedException.class, () -> adapter.toIdentity(payload("user@gmail.com", false))
		);

		assertEquals(AuthenticationFailedException.INVALID_CREDENTIALS, error.getMessage());
		assertEquals("Google account email is not verified", error.detail());
	}

	@Test
	void shouldRejectAMissingEmailVerifiedClaim() {
		assertThrows(
			AuthenticationFailedException.class, () -> adapter.toIdentity(payload("user@gmail.com", null))
		);
	}

	@Test
	void shouldRejectADomainThatIsNotAllowed() {
		AuthenticationFailedException error = assertThrows(
			AuthenticationFailedException.class, () -> adapter.toIdentity(payload("user@other.com", true))
		);
		assertEquals(AuthenticationFailedException.INVALID_CREDENTIALS, error.getMessage());
		assertEquals("Google account domain is not allowed", error.detail());
	}

	@Test
	void shouldTreatATextThatIsNotAJwtAsAnInvalidToken() {
		AuthenticationFailedException error = assertThrows(
			AuthenticationFailedException.class, () -> adapter.verifyIdToken("invalido")
		);

		assertEquals(AuthenticationFailedException.INVALID_CREDENTIALS, error.getMessage());
		assertEquals("Invalid Google id_token", error.detail());
	}

	@Test
	void should_mapCertFetchFailure_toDependencyUnavailable() {
		GoogleIdentityVerifierAdapter failing = new GoogleIdentityVerifierAdapter(
			new GoogleAuthProperties(List.of("client-1"), List.of("gmail.com"))
		) {
			@Override
			GoogleIdToken verifyToken(String idToken) throws IOException {
				throw new IOException("certs unreachable");
			}
		};

		AuthDependencyUnavailableException error = assertThrows(
			AuthDependencyUnavailableException.class, () -> failing.verifyIdToken("token")
		);

		assertEquals(AuthDependencyUnavailableException.CLIENT_MESSAGE, error.getMessage());
		assertEquals("Failed to verify Google id_token", error.detail());
	}

	@Test
	void should_mapGeneralSecurityFailure_toDependencyUnavailable() {
		GoogleIdentityVerifierAdapter failing = new GoogleIdentityVerifierAdapter(
			new GoogleAuthProperties(List.of("client-1"), List.of("gmail.com"))
		) {
			@Override
			GoogleIdToken verifyToken(String idToken) throws GeneralSecurityException {
				throw new GeneralSecurityException("bad key");
			}
		};

		AuthDependencyUnavailableException error = assertThrows(
			AuthDependencyUnavailableException.class, () -> failing.verifyIdToken("token")
		);

		assertEquals(AuthDependencyUnavailableException.CLIENT_MESSAGE, error.getMessage());
		assertEquals("Failed to verify Google id_token", error.detail());
	}

	@Test
	void should_mapNullToken_toInvalidCredentials() {
		GoogleIdentityVerifierAdapter failing = new GoogleIdentityVerifierAdapter(
			new GoogleAuthProperties(List.of("client-1"), List.of("gmail.com"))
		) {
			@Override
			GoogleIdToken verifyToken(String idToken) {
				return null;
			}
		};

		AuthenticationFailedException error = assertThrows(
			AuthenticationFailedException.class, () -> failing.verifyIdToken("token")
		);

		assertEquals(AuthenticationFailedException.INVALID_CREDENTIALS, error.getMessage());
		assertEquals("Invalid Google id_token", error.detail());
	}

	@Test
	void should_allowAnyDomain_when_allowedDomainsEmpty() {
		GoogleIdentityVerifierAdapter open = new GoogleIdentityVerifierAdapter(
			new GoogleAuthProperties(List.of("client-1"), List.of())
		);

		GoogleIdentity identity = open.toIdentity(payload("user@anywhere.org", true));

		assertEquals("user@anywhere.org", identity.email());
	}

	@Test
	void should_acceptHostedDomainEvenWhenEmailDomainDiffers() {
		GoogleIdToken.Payload payload = payload("user@personal.com", true);
		payload.setHostedDomain("gmail.com");

		assertEquals("sub-1", adapter.toIdentity(payload).sub());
	}

	@Test
	void should_useAudienceObject_when_audienceListEmpty() {
		GoogleIdToken.Payload payload = payload("user@gmail.com", true);
		payload.setAudience("audience-as-string");
		payload.set("aud", "audience-as-string");

		GoogleIdentity identity = adapter.toIdentity(payload);

		assertEquals("audience-as-string", identity.audience());
	}

	@Test
	void should_rejectBlankEmail_when_domainsAreRestricted() {
		GoogleIdToken.Payload payload = payload(" ", true);
		payload.setEmail("not-an-email");

		assertThrows(AuthenticationFailedException.class, () -> adapter.toIdentity(payload));
	}

	@Test
	void should_applyHttpTimeouts() {
		HttpURLConnection connection = mock(HttpURLConnection.class);

		assertSame(connection, GoogleIdentityVerifierAdapter.applyTimeouts(connection));
		verify(connection).setConnectTimeout(3_000);
		verify(connection).setReadTimeout(3_000);
	}

	@Test
	void should_openTimedConnectionFactoryWithTimeouts() throws Exception {
		GoogleIdentityVerifierAdapter.TimedConnectionFactory factory =
			new GoogleIdentityVerifierAdapter.TimedConnectionFactory();

		HttpURLConnection connection = factory.openConnection(new java.net.URL("http://127.0.0.1:9"));
		try {
			assertEquals(3_000, connection.getConnectTimeout());
			assertEquals(3_000, connection.getReadTimeout());
		} finally {
			connection.disconnect();
		}
	}

	@Test
	void should_mapVerifiedTokenThroughVerifyIdToken() throws Exception {
		GoogleIdToken token = mock(GoogleIdToken.class);
		when(token.getPayload()).thenReturn(payload("user@gmail.com", true));
		GoogleIdentityVerifierAdapter verifying = new GoogleIdentityVerifierAdapter(
			new GoogleAuthProperties(List.of("client-1"), List.of("gmail.com"))
		) {
			@Override
			GoogleIdToken verifyToken(String idToken) {
				return token;
			}
		};

		assertEquals("sub-1", verifying.verifyIdToken("token").sub());
	}

	@Test
	void should_invokeRealVerifyTokenForMalformedJwt() {
		assertThrows(Exception.class, () -> adapter.verifyToken("invalido"));
	}

	@Test
	void should_useFirstAudienceWhenAudienceListPresent() {
		GoogleIdToken.Payload payload = payload("user@gmail.com", true);
		payload.setAudience(List.of("client-from-list", "client-2"));

		assertEquals("client-from-list", adapter.toIdentity(payload).audience());
	}
}
