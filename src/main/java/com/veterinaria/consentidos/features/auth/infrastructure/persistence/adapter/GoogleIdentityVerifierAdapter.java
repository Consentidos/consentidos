package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.veterinaria.consentidos.features.auth.domain.entity.GoogleIdentity;
import com.veterinaria.consentidos.features.auth.domain.repository.GoogleIdentityVerifier;
import com.veterinaria.consentidos.features.auth.infrastructure.config.GoogleAuthProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;

@Component
public class GoogleIdentityVerifierAdapter implements GoogleIdentityVerifier {

    private final GoogleIdTokenVerifier verifier;
    private final GoogleAuthProperties properties;

    public GoogleIdentityVerifierAdapter(GoogleAuthProperties properties) {
        this.properties = properties;
        this.verifier = new GoogleIdTokenVerifier.Builder(new NetHttpTransport(), GsonFactory.getDefaultInstance())
            .setAudience(properties.getClientIds())
            .build();
    }

    @Override
    public GoogleIdentity verifyIdToken(String idToken) {
        try {
            GoogleIdToken token = verifier.verify(idToken);
            if (token == null) {
                throw new SecurityException("Invalid Google id_token");
            }

            return toIdentity(token.getPayload());
        } catch (IllegalArgumentException ex) {
            // The parser rejects text that is not a JWT at all.
            throw new SecurityException("Invalid Google id_token", ex);
        } catch (GeneralSecurityException | IOException ex) {
            throw new SecurityException("Failed to verify Google id_token", ex);
        }
    }

    GoogleIdentity toIdentity(GoogleIdToken.Payload payload) {
        if (!Boolean.TRUE.equals(payload.getEmailVerified())) {
            throw new SecurityException("Google account email is not verified");
        }
        if (!isDomainAllowed(payload.getHostedDomain(), payload.getEmail())) {
            throw new SecurityException("Google account domain is not allowed");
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


