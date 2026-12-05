package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.veterinaria.consentidos.features.auth.domain.entity.GoogleIdentity;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.infrastructure.config.GoogleAuthProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
}
