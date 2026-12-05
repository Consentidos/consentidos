package com.veterinaria.consentidos.core.middleware;

import org.springframework.web.context.request.WebRequest;
import org.springframework.web.util.HtmlUtils;

/**
 * Sanitizes {@link WebRequest} descriptions for error JSON bodies.
 * Callers that put the path into a response must still wrap {@link #raw(WebRequest)}
 * with {@link HtmlUtils#htmlEscape(String)} at the put site so SAST sees a known sanitizer.
 */
public final class SafeErrorPath {

    private static final int MAX_SAFE_PATH_LENGTH = 256;

    private SafeErrorPath() {
    }

    /**
     * Path-safe subset of the request description, HTML-escaped.
     * Prefer {@code HtmlUtils.htmlEscape(raw(request))} at ResponseEntity put sites.
     */
    public static String from(WebRequest request) {
        return HtmlUtils.htmlEscape(raw(request));
    }

    /**
     * Path-safe subset of the request description (not HTML-escaped).
     * Stops at query/fragment/matrix or any non-path character.
     */
    public static String raw(WebRequest request) {
        String description = request.getDescription(false);
        if (description.isBlank()) {
            return "";
        }
        String path = description.startsWith("uri=") ? description.substring(4) : description;
        StringBuilder safe = new StringBuilder(Math.min(path.length(), MAX_SAFE_PATH_LENGTH));
        for (int i = 0; i < path.length() && safe.length() < MAX_SAFE_PATH_LENGTH; i++) {
            char c = path.charAt(i);
            if (!isSafePathChar(c)) {
                break;
            }
            safe.append(c);
        }
        return safe.toString();
    }

    private static boolean isSafePathChar(char c) {
        return (c >= 'a' && c <= 'z')
            || (c >= 'A' && c <= 'Z')
            || (c >= '0' && c <= '9')
            || c == '/'
            || c == '-'
            || c == '_'
            || c == '.'
            || c == ':';
    }
}
