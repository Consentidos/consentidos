package com.veterinaria.consentidos.features.auth.infrastructure.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import com.veterinaria.consentidos.features.auth.presentation.filter.SessionAuthenticationFilter;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthCsrfSupport;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthSessionCookieSupport;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

@Configuration
public class AuthSessionFilterConfiguration {

	@Bean
	public SessionAuthenticationFilter sessionAuthenticationFilter(
		RefreshTokenSessionRepository refreshTokenSessionRepository,
		AuthSessionCookieSupport sessionCookieSupport,
		AuthCsrfSupport csrfSupport,
		ObjectMapper objectMapper
	) {
		return new SessionAuthenticationFilter(
			refreshTokenSessionRepository,
			sessionCookieSupport,
			csrfSupport,
			objectMapper
		);
	}

	@Bean
	public FilterRegistrationBean<SessionAuthenticationFilter> sessionAuthenticationFilterRegistration(
		SessionAuthenticationFilter filter
	) {
		FilterRegistrationBean<SessionAuthenticationFilter> registration = new FilterRegistrationBean<>();
		registration.setFilter(filter);
		registration.addUrlPatterns("/api/*");
		registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
		return registration;
	}
}
