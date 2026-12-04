package com.veterinaria.consentidos.features.auth.presentation.advice;

import com.veterinaria.consentidos.features.auth.presentation.support.AuthCsrfSupport.CsrfValidationException;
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

	@ExceptionHandler(CsrfValidationException.class)
	public ResponseEntity<Map<String, Object>> handleCsrfValidation(
		CsrfValidationException ex,
		WebRequest request
	) {
		Map<String, Object> body = new HashMap<>();
		body.put("timestamp", LocalDateTime.now(ZoneId.systemDefault()));
		body.put("status", HttpStatus.FORBIDDEN.value());
		body.put("error", "Forbidden");
		body.put("message", ex.getMessage());
		body.put("path", request.getDescription(false).replace("uri=", ""));
		return new ResponseEntity<>(body, HttpStatus.FORBIDDEN);
	}
}
