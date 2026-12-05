package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.DefaultConnectionFactory;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.veterinaria.consentidos.features.auth.domain.entity.GoogleIdentity;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthDependencyUnavailableException;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.domain.repository.GoogleIdentityVerifier;
import com.veterinaria.consentidos.features.auth.infrastructure.config.GoogleAuthProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.GeneralSecurityException;
import java.util.List;

@Component
public class GoogleIdentityVerifierAdapter implements GoogleIdentityVerifier {

	private static final int CONNECT_TIMEOUT_MS = 3_000;
	private static final int READ_TIMEOUT_MS = 3_000;

	private final GoogleIdTokenVerifier verifier;
	private final GoogleAuthProperties properties;

	@Autowired
	public GoogleIdentityVerifierAdapter(GoogleAuthProperties properties) {
		this.properties = properties;
		this.verifier = buildVerifier(properties);
	}

	private static GoogleIdTokenVerifier buildVerifier(GoogleAuthProperties properties) {
		NetHttpTransport transport = new NetHttpTransport.Builder()
			.setConnectionFactory(new TimedConnectionFactory())
			.build();
		return new GoogleIdTokenVerifier.Builder(transport, GsonFactory.getDefaultInstance())
			.setAudience(properties.getClientIds())
			.build();
	}

	static HttpURLConnection applyTimeouts(HttpURLConnection connection) {
		connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
		connection.setReadTimeout(READ_TIMEOUT_MS);
		return connection;
	}

	static final class TimedConnectionFactory extends DefaultConnectionFactory {
		@Override
		public HttpURLConnection openConnection(URL url) throws IOException {
			return applyTimeouts(super.openConnection(url));
		}
	}

	@Override
	public GoogleIdentity verifyIdToken(String idToken) {
		try {
			GoogleIdToken token = verifyToken(idToken);
			if (token == null) {
				throw AuthenticationFailedException.invalidCredentials("Invalid Google id_token");
			}

			return toIdentity(token.getPayload());
		} catch (IllegalArgumentException ex) {
			// The parser rejects text that is not a JWT at all.
			throw AuthenticationFailedException.invalidCredentials("Invalid Google id_token", ex);
		} catch (GeneralSecurityException | IOException ex) {
			throw AuthDependencyUnavailableException.unavailable("Failed to verify Google id_token", ex);
		}
	}

	/** Package-visible so same-package tests can stub Google without a second Spring constructor. */
	GoogleIdToken verifyToken(String idToken) throws GeneralSecurityException, IOException {
		return verifier.verify(idToken);
	}

	GoogleIdentity toIdentity(GoogleIdToken.Payload payload) {
		if (!Boolean.TRUE.equals(payload.getEmailVerified())) {
			throw AuthenticationFailedException.invalidCredentials("Google account email is not verified");
		}
		if (!isDomainAllowed(payload.getHostedDomain(), payload.getEmail())) {
			throw AuthenticationFailedException.invalidCredentials("Google account domain is not allowed");
		}

		return new GoogleIdentity(
			payload.getSubject(),
			payload.getEmail(),
			(String) payload.get("name"),
			(String) payload.get("picture"),
			payload.getIssuer(),
			payload.getAudienceAsList() != null && !payload.getAudienceAsList().isEmpty()
				? payload.getAudienceAsList().get(0)
				: String.valueOf(payload.getAudience())
		);
	}

	private boolean isDomainAllowed(String hostedDomain, String email) {
		List<String> allowedDomains = properties.getAllowedDomains();
		if (allowedDomains == null || allowedDomains.isEmpty()) {
			return true;
		}

		String normalizedHostedDomain = normalizeDomain(hostedDomain);
		String normalizedEmailDomain = extractEmailDomain(email);

		return allowedDomains.stream()
			.map(this::normalizeDomain)
			.anyMatch(allowed -> allowed.equals(normalizedHostedDomain) || allowed.equals(normalizedEmailDomain));
	}

	private String extractEmailDomain(String email) {
		if (email == null || email.isBlank() || !email.contains("@")) {
			return "";
		}

		return normalizeDomain(email.substring(email.lastIndexOf('@') + 1));
	}

	private String normalizeDomain(String domain) {
		return domain == null ? "" : domain.trim().toLowerCase();
	}
}
