package com.veterinaria.consentidos.core.config;

import com.veterinaria.consentidos.features.auth.presentation.filter.SessionAuthenticationFilter;
import com.veterinaria.consentidos.support.RedisTestcontainersInitializer;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.filter.CorsFilter;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ApiCorsConfigurationTest {

    private static final String ALLOWED = "https://app.example.com";
    private static final String OTHER = "https://evil.example";

    @Nested
    @SpringBootTest(properties = "cors.allowed-origins=" + ALLOWED)
    @ContextConfiguration(initializers = RedisTestcontainersInitializer.class)
    @AutoConfigureMockMvc
    @TestPropertySource(locations = "file:src/main/resources/application.properties")
    class WithAnAllowedOrigin {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private FilterRegistrationBean<CorsFilter> corsFilterRegistration;

        @Autowired
        private FilterRegistrationBean<SessionAuthenticationFilter> sessionAuthenticationFilterRegistration;

        @Test
        void corsFilterIsRegisteredBeforeSessionAuthentication() {
            assertTrue(
                corsFilterRegistration.getOrder() < sessionAuthenticationFilterRegistration.getOrder(),
                "CORS must wrap auth so 401/403 keep Access-Control-* headers"
            );
        }

        @Test
        void unauthorizedProtectedRequestStillReceivesCorsHeaders() throws Exception {
            mockMvc.perform(get("/api/auth/session").header("Origin", ALLOWED))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required"))
                .andExpect(header().string("Access-Control-Allow-Origin", ALLOWED))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
        }

        @Test
        void preflightFromTheAllowedOriginIsAccepted() throws Exception {
            mockMvc.perform(options("/api/health")
                    .header("Origin", ALLOWED)
                    .header("Access-Control-Request-Method", "GET")
                    .header("Access-Control-Request-Headers", "Authorization, X-Device-Id"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ALLOWED))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
        }

        @Test
        void preflightAllowsTheDefaultCsrfHeaderOnMutations() throws Exception {
            mockMvc.perform(options("/api/auth/refresh")
                    .header("Origin", ALLOWED)
                    .header("Access-Control-Request-Method", "POST")
                    .header("Access-Control-Request-Headers", "Content-Type, X-Token-CSRF"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ALLOWED))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"))
                .andExpect(header().string("Access-Control-Allow-Headers", "Content-Type, X-Token-CSRF"));
        }

        @Test
        void preflightFromAnotherOriginIsRejected() throws Exception {
            mockMvc.perform(options("/api/health")
                    .header("Origin", OTHER)
                    .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        }

        @Test
        void actualRequestExposesTheCorrelationIdAndRetryAfterWithCredentials() throws Exception {
            mockMvc.perform(get("/api/health").header("Origin", ALLOWED))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ALLOWED))
                .andExpect(header().string("Access-Control-Expose-Headers", "X-Correlation-ID, Retry-After"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
        }
    }

    @Nested
    @SpringBootTest(properties = {
        "cors.allowed-origins=" + ALLOWED,
        "auth.csrf.header-name=X-Custom-CSRF"
    })
    @ContextConfiguration(initializers = RedisTestcontainersInitializer.class)
    @AutoConfigureMockMvc
    @TestPropertySource(locations = "file:src/main/resources/application.properties")
    class WithCustomCsrfHeaderName {

        @Autowired
        private MockMvc mockMvc;

        @Test
        void preflightAllowsTheConfiguredCsrfHeader() throws Exception {
            mockMvc.perform(options("/api/auth/logout")
                    .header("Origin", ALLOWED)
                    .header("Access-Control-Request-Method", "POST")
                    .header("Access-Control-Request-Headers", "Content-Type, X-Custom-CSRF"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ALLOWED))
                .andExpect(header().string("Access-Control-Allow-Headers", "Content-Type, X-Custom-CSRF"));
        }

        @Test
        void preflightRejectsTheDefaultCsrfHeaderWhenRenamed() throws Exception {
            mockMvc.perform(options("/api/auth/logout")
                    .header("Origin", ALLOWED)
                    .header("Access-Control-Request-Method", "POST")
                    .header("Access-Control-Request-Headers", "X-Token-CSRF"))
                .andExpect(status().isForbidden());
        }
    }

    @Nested
    @SpringBootTest(properties = "cors.allowed-origins=")
    @ContextConfiguration(initializers = RedisTestcontainersInitializer.class)
    @AutoConfigureMockMvc
    @TestPropertySource(locations = "file:src/main/resources/application.properties")
    class WithoutOrigins {

        @Autowired
        private MockMvc mockMvc;

        @Test
        void sendsNoCorsHeaders() throws Exception {
            mockMvc.perform(get("/api/health").header("Origin", ALLOWED))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        }
    }
}
