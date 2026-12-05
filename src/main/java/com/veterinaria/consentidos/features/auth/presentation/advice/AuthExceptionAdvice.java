package com.veterinaria.consentidos.features.auth.presentation.advice;

import com.veterinaria.consentidos.core.middleware.SafeErrorPath;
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
		body.put("path", HtmlUtils.htmlEscape(SafeErrorPath.raw(request)));
		return body;
	}
}
