package com.veterinaria.consentidos.features.auth.infrastructure.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import com.veterinaria.consentidos.features.auth.presentation.filter.SessionAuthenticationFilter;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthCsrfSupport;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthSessionCookieSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@ExtendWith(MockitoExtension.class)
class AuthSessionFilterConfigurationTest {

	@Mock
	private RefreshTokenSessionRepository refreshTokenSessionRepository =
		mock(RefreshTokenSessionRepository.class);

	@Mock
	private AuthSessionCookieSupport sessionCookieSupport = mock(AuthSessionCookieSupport.class);

	@Mock
	private AuthCsrfSupport csrfSupport = mock(AuthCsrfSupport.class);

	@Test
	void should_registerFilterOnApiPathsAfterCors() {
		AuthSessionFilterConfiguration configuration = new AuthSessionFilterConfiguration();
		SessionAuthenticationFilter filter = configuration.sessionAuthenticationFilter(
			refreshTokenSessionRepository,
			sessionCookieSupport,
			csrfSupport,
			new ObjectMapper()
		);
		FilterRegistrationBean<SessionAuthenticationFilter> registration =
			configuration.sessionAuthenticationFilterRegistration(filter);

		assertNotNull(filter);
		assertEquals(filter, registration.getFilter());
		assertTrue(registration.getUrlPatterns().contains("/api/*"));
		assertEquals(Ordered.HIGHEST_PRECEDENCE + 20, registration.getOrder());
	}
}
