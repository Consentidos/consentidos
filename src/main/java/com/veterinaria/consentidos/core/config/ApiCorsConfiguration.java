package com.veterinaria.consentidos.core.config;

import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthCsrfProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.List;

/**
 * CORS for {@code /api/**} as a servlet filter, so it also covers Actuator's {@code /api/health},
 * which does not use the MVC {@code CorsRegistry}. Without origins nothing is registered and only
 * same-origin calls work (the case behind Kong).
 *
 * <p>Registered ahead of {@code SessionAuthenticationFilter} so 401/403 from auth still carry
 * CORS headers for allowed browser origins.
 */
@Configuration
public class ApiCorsConfiguration {

    /** Must stay lower than {@code SessionAuthenticationFilter} registration (HIGHEST + 20). */
    static final int CORS_FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE + 10;

    @Bean
    public CorsFilter corsFilter(
        @Value("${cors.allowed-origins:}") String rawAllowedOrigins,
        AuthCsrfProperties csrfProperties
    ) {
        AllowedOrigins allowedOrigins = AllowedOrigins.parse(rawAllowedOrigins);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        if (!allowedOrigins.isEmpty()) {
            source.registerCorsConfiguration("/api/**", corsFor(allowedOrigins, csrfProperties.getHeaderName()));
        }
        return new CorsFilter(source);
    }

    @Bean
    public FilterRegistrationBean<CorsFilter> corsFilterRegistration(CorsFilter corsFilter) {
        FilterRegistrationBean<CorsFilter> registration = new FilterRegistrationBean<>(corsFilter);
        registration.setOrder(CORS_FILTER_ORDER);
        return registration;
    }

    private static CorsConfiguration corsFor(AllowedOrigins allowedOrigins, String csrfHeaderName) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(allowedOrigins.values());
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of(
            "Authorization",
            "Content-Type",
            "X-Device-Id",
            "X-Correlation-ID",
            csrfHeaderName
        ));
        cors.setExposedHeaders(List.of("X-Correlation-ID", "Retry-After"));
        // Session cookie auth (spec 003): credentials required when origins are configured.
        cors.setAllowCredentials(true);
        return cors;
    }
}
