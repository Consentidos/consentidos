package com.veterinaria.consentidos.features.auth.presentation.advice;

import com.veterinaria.consentidos.features.auth.domain.exception.AuthDependencyUnavailableException;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthCsrfSupport;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthCsrfSupport.CsrfValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AuthExceptionAdvice {

	private static final int MAX_SAFE_PATH_LENGTH = 256;

	@ExceptionHandler(AuthenticationFailedException.class)
	public ResponseEntity<Map<String, Object>> handleAuthenticationFailed(
		AuthenticationFailedException ex,
		WebRequest request
	) {
		log.warn("Authentication failed: {}", ex.detail());
		return error(HttpStatus.UNAUTHORIZED, "Unauthorized", ex.clientMessage(), request);
	}

	@ExceptionHandler(AuthDependencyUnavailableException.class)
	public ResponseEntity<Map<String, Object>> handleDependencyUnavailable(
		AuthDependencyUnavailableException ex,
		WebRequest request
	) {
		log.error("Authentication dependency unavailable: {}", ex.detail());
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
			.header(HttpHeaders.RETRY_AFTER, Long.toString(ex.retryAfterSeconds()))
			.body(errorBody(
				HttpStatus.SERVICE_UNAVAILABLE,
				"Service Unavailable",
				AuthDependencyUnavailableException.CLIENT_MESSAGE,
				request
			));
	}

	@ExceptionHandler(CsrfValidationException.class)
	public ResponseEntity<Map<String, Object>> handleCsrfValidation(
		CsrfValidationException ignored,
		WebRequest request
	) {
		return error(HttpStatus.FORBIDDEN, "Forbidden", AuthCsrfSupport.FAILURE_MESSAGE, request);
	}

	private static ResponseEntity<Map<String, Object>> error(
		HttpStatus status,
		String error,
		String message,
		WebRequest request
	) {
		return ResponseEntity.status(status).body(errorBody(status, error, message, request));
	}

	private static Map<String, Object> errorBody(
		HttpStatus status,
		String error,
		String message,
		WebRequest request
	) {
		Map<String, Object> body = new HashMap<>();
		body.put("timestamp", LocalDateTime.now(ZoneId.systemDefault()));
		body.put("status", status.value());
		body.put("error", HtmlUtils.htmlEscape(error));
		body.put("message", HtmlUtils.htmlEscape(message));
		// HtmlUtils must wrap the request-derived value at this call site for SAST.
		body.put("path", HtmlUtils.htmlEscape(rawSafePath(request)));
		return body;
	}

	/**
	 * WebRequest descriptions can include attacker-controlled URI text. Keep only a short,
	 * path-safe subset so error JSON is not an XSS sink.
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
			// Stop at query/fragment/matrix or any non-path character (do not skip — skipping
			// would glue attacker text like "script" onto the path).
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
