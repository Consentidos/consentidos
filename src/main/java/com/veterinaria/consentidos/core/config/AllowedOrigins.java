package com.veterinaria.consentidos.core.config;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Exact browser origins ({@code http(s)://host[:port]}) allowed to call the API cross-origin.
 * Parsed once from {@code CORS_ALLOWED_ORIGINS}; wildcards are rejected so they can never be
 * combined with credentials.
 */
public record AllowedOrigins(List<String> values) {

    private static final Set<String> SCHEMES = Set.of("http", "https");

    public AllowedOrigins {
        values = List.copyOf(values);
    }

    public static AllowedOrigins parse(String raw) {
        if (raw == null) {
            return new AllowedOrigins(List.of());
        }
        return new AllowedOrigins(Arrays.stream(raw.split(","))
            .map(String::trim)
            .filter(origin -> !origin.isEmpty())
            .map(AllowedOrigins::requireOrigin)
            .toList());
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }

    private static String requireOrigin(String candidate) {
        if (!isOrigin(candidate)) {
            throw new IllegalArgumentException("CORS_ALLOWED_ORIGINS contains '" + candidate
                + "', expected exact origins like https://app.example.com (no wildcard, path or credentials)");
        }
        return candidate;
    }

    private static boolean isOrigin(String candidate) {
        try {
            URI uri = new URI(candidate);
            return uri.getScheme() != null && SCHEMES.contains(uri.getScheme())
                && uri.getHost() != null
                && uri.getRawUserInfo() == null
                && uri.getRawPath().isEmpty()
                && uri.getRawQuery() == null
                && uri.getRawFragment() == null;
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
