package com.veterinaria.consentidos.features.auth.presentation.advice;

import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthCsrfSupport.CsrfValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AuthExceptionAdvice {

	private static final Logger log = LoggerFactory.getLogger(AuthExceptionAdvice.class);

	@ExceptionHandler(AuthenticationFailedException.class)
	public ResponseEntity<Map<String, Object>> handleAuthenticationFailed(
		AuthenticationFailedException ex,
		WebRequest request
	) {
		log.warn("Authentication failed: {}", ex.detail());
		return error(HttpStatus.UNAUTHORIZED, "Unauthorized", ex.getMessage(), request);
	}

	@ExceptionHandler(CsrfValidationException.class)
	public ResponseEntity<Map<String, Object>> handleCsrfValidation(
		CsrfValidationException ex,
		WebRequest request
	) {
		return error(HttpStatus.FORBIDDEN, "Forbidden", ex.getMessage(), request);
	}

	private static ResponseEntity<Map<String, Object>> error(
		HttpStatus status,
		String error,
		String message,
		WebRequest request
	) {
		Map<String, Object> body = new HashMap<>();
		body.put("timestamp", LocalDateTime.now(ZoneId.systemDefault()));
		body.put("status", status.value());
		body.put("error", error);
		body.put("message", message);
		body.put("path", request.getDescription(false).replace("uri=", ""));
		return new ResponseEntity<>(body, status);
	}
}
