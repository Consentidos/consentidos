package com.veterinaria.consentidos.features.auth.presentation.support;

import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthCsrfProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * Validates the Custom Request Header CSRF check ({@code X-Token-CSRF: 1} by default)
 * required on cookie-authenticated mutations. Not Synchronizer Token / not Double Submit.
 */
@Component
public class AuthCsrfSupport {

	public static final String FAILURE_MESSAGE = "CSRF validation failed";

	private final AuthCsrfProperties properties;

	public AuthCsrfSupport(AuthCsrfProperties properties) {
		this.properties = properties;
	}

	public String headerName() {
		return properties.getHeaderName();
	}

	public void requireValid(HttpServletRequest request) {
		String value = request.getHeader(properties.getHeaderName());
		if (!properties.getHeaderValue().equals(value)) {
			throw new CsrfValidationException(FAILURE_MESSAGE);
		}
	}

	public static final class CsrfValidationException extends RuntimeException {
		public CsrfValidationException(String message) {
			super(message);
		}
	}
}
