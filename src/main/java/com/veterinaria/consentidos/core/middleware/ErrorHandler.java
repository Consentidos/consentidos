package com.veterinaria.consentidos.core.middleware;

import com.veterinaria.consentidos.features.person.domain.exception.PersonAlreadyExistsException;
import com.veterinaria.consentidos.features.person.domain.exception.PersonNotFoundException;
import com.veterinaria.consentidos.features.auth.domain.exception.LoginTemporarilyBlockedException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * Global exception handler for the application
 */
@Slf4j
@ControllerAdvice
public class ErrorHandler {

    private static final int MAX_SAFE_PATH_LENGTH = 256;

    /**
     * Handles validation errors
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidationExceptions(
        MethodArgumentNotValidException ex, WebRequest request) {

        Map<String, Object> response = new HashMap<>();
        Map<String, String> errors = new HashMap<>();

        ex.getBindingResult().getFieldErrors().forEach(error ->
            errors.put(
                HtmlUtils.htmlEscape(error.getField()),
                HtmlUtils.htmlEscape(error.getDefaultMessage() == null ? "" : error.getDefaultMessage())
            )
        );

        response.put("timestamp", LocalDateTime.now());
        response.put("status", HttpStatus.BAD_REQUEST.value());
        response.put("error", HtmlUtils.htmlEscape("Validation Failed"));
        response.put("message", HtmlUtils.htmlEscape("Invalid input parameters"));
        response.put("errors", errors);
        response.put("path", HtmlUtils.htmlEscape(rawSafePath(request)));

        return new ResponseEntity<>(response, HttpStatus.BAD_REQUEST);
    }

    /**
     * Handles person not found exceptions
     */
    @ExceptionHandler(PersonNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handlePersonNotFoundException(
        PersonNotFoundException ex, WebRequest request) {

        Map<String, Object> response = createErrorResponse(
            HttpStatus.NOT_FOUND,
            "Not Found",
            ex.getMessage(),
            request
        );

        return new ResponseEntity<>(response, HttpStatus.NOT_FOUND);
    }

    /**
     * Handles person already exists exceptions
     */
    @ExceptionHandler(PersonAlreadyExistsException.class)
    public ResponseEntity<Map<String, Object>> handlePersonAlreadyExistsException(
        PersonAlreadyExistsException ex, WebRequest request) {

        Map<String, Object> response = createErrorResponse(
            HttpStatus.CONFLICT,
            "Conflict",
            ex.getMessage(),
            request
        );

        return new ResponseEntity<>(response, HttpStatus.CONFLICT);
    }

    /**
     * Handles illegal argument exceptions
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgumentException(
        IllegalArgumentException ex, WebRequest request) {

        Map<String, Object> response = createErrorResponse(
            HttpStatus.BAD_REQUEST,
            "Invalid Argument",
            ex.getMessage(),
            request
        );

        return new ResponseEntity<>(response, HttpStatus.BAD_REQUEST);
    }

    /**
     * Safety net for residual {@link SecurityException}s. Auth failures should use
     * {@code AuthenticationFailedException} (opaque client message). Do not echo
     * {@code ex.getMessage()} to browsers.
     */
    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, Object>> handleSecurityException(
        SecurityException ex, WebRequest request) {

        log.warn("SecurityException caught by fallback handler: {}", ex.toString());

        Map<String, Object> response = createErrorResponse(
            HttpStatus.UNAUTHORIZED,
            "Unauthorized",
            "Authentication required",
            request
        );

        return new ResponseEntity<>(response, HttpStatus.UNAUTHORIZED);
    }

    /**
     * Handles a login blocked by the attempt limit: 429 and how long to wait
     */
    @ExceptionHandler(LoginTemporarilyBlockedException.class)
    public ResponseEntity<Map<String, Object>> handleLoginTemporarilyBlocked(
        LoginTemporarilyBlockedException ex, WebRequest request) {

        Map<String, Object> response = createErrorResponse(
            HttpStatus.TOO_MANY_REQUESTS,
            "Too Many Requests",
            ex.getMessage(),
            request
        );

        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
            .header(HttpHeaders.RETRY_AFTER, Long.toString(ex.retryAfterSeconds()))
            .body(response);
    }

    /**
     * Handles a missing or unparseable request body
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleUnreadableBody(
        HttpMessageNotReadableException ignored, WebRequest request) {

        Map<String, Object> response = createErrorResponse(
            HttpStatus.BAD_REQUEST,
            "Malformed Request",
            "Request body is missing or unreadable",
            request
        );

        return new ResponseEntity<>(response, HttpStatus.BAD_REQUEST);
    }

    /**
     * Handles all other exceptions. Spring MVC exceptions that declare their own status
     * (unknown route, unsupported method, missing header...) keep it; the rest are 500.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGenericException(
        Exception ex, WebRequest request) {

        if (ex instanceof ErrorResponse errorResponse) {
            HttpStatus status = HttpStatus.valueOf(errorResponse.getStatusCode().value());
            Map<String, Object> response = createErrorResponse(
                status, status.getReasonPhrase(), status.getReasonPhrase(), request);
            return new ResponseEntity<>(response, status);
        }

        log.error("Unhandled exception", ex);

        Map<String, Object> response = createErrorResponse(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "Internal Server Error",
            "An unexpected error occurred",
            request
        );

        return new ResponseEntity<>(response, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    /**
     * Creates a standardized error response
     */
    private Map<String, Object> createErrorResponse(
        HttpStatus status, String error, String message, WebRequest request) {

        Map<String, Object> response = new HashMap<>();
        response.put("timestamp", LocalDateTime.now());
        response.put("status", status.value());
        response.put("error", HtmlUtils.htmlEscape(error));
        response.put("message", HtmlUtils.htmlEscape(message));
        // HtmlUtils must wrap the request-derived value at this call site for SAST.
        response.put("path", HtmlUtils.htmlEscape(rawSafePath(request)));

        return response;
    }

    /**
     * WebRequest descriptions can include attacker-controlled URI text. Keep only a short,
     * path-safe subset; callers must HTML-escape before putting into a response body.
     */
    static String safePath(WebRequest request) {
        return HtmlUtils.htmlEscape(rawSafePath(request));
    }

    private static String rawSafePath(WebRequest request) {
        String raw = request.getDescription(false);
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String path = raw.startsWith("uri=") ? raw.substring(4) : raw;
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
