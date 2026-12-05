package com.veterinaria.consentidos.features.auth.presentation.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.veterinaria.consentidos.features.auth.application.command.LoginWithGoogleCommand;
import com.veterinaria.consentidos.features.auth.application.command.LogoutCommand;
import com.veterinaria.consentidos.features.auth.application.command.RefreshSessionCommand;
import com.veterinaria.consentidos.features.auth.application.usecase.LoginWithGoogleUseCase;
import com.veterinaria.consentidos.features.auth.application.usecase.LogoutUseCase;
import com.veterinaria.consentidos.features.auth.application.usecase.RefreshSessionUseCase;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthSessionOutcome;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthDependencyUnavailableException;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.domain.exception.LoginTemporarilyBlockedException;
import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthCsrfProperties;
import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthSessionCookieProperties;
import com.veterinaria.consentidos.features.auth.presentation.advice.AuthExceptionAdvice;
import com.veterinaria.consentidos.features.auth.presentation.filter.SessionAuthenticationFilter;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthCsrfSupport;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthSessionCookieSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import com.veterinaria.consentidos.core.middleware.ErrorHandler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AuthController.class)
@AutoConfigureMockMvc(addFilters = false)
@EnableConfigurationProperties({AuthSessionCookieProperties.class, AuthCsrfProperties.class})
@Import({
	AuthSessionCookieSupport.class,
	AuthCsrfSupport.class,
	AuthExceptionAdvice.class,
	ErrorHandler.class,
	AuthControllerTest.AuthUseCaseMocks.class
})
class AuthControllerTest {

	private static final String CSRF = "X-Token-CSRF";
	private static final String COOKIE = "consentidos_session";

	@TestConfiguration
	static class AuthUseCaseMocks {
		@Bean
		LoginWithGoogleUseCase loginWithGoogleUseCase() {
			return Objects.requireNonNull(mock(LoginWithGoogleUseCase.class));
		}

		@Bean
		RefreshSessionUseCase refreshSessionUseCase() {
			return Objects.requireNonNull(mock(RefreshSessionUseCase.class));
		}

		@Bean
		LogoutUseCase logoutUseCase() {
			return Objects.requireNonNull(mock(LogoutUseCase.class));
		}
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private LoginWithGoogleUseCase loginWithGoogleUseCase;

	@Autowired
	private RefreshSessionUseCase refreshSessionUseCase;

	@Autowired
	private LogoutUseCase logoutUseCase;

	@BeforeEach
	void resetUseCaseMocks() {
		reset(loginWithGoogleUseCase, refreshSessionUseCase, logoutUseCase);
	}

	@Test
	void loginShouldReturnSessionPayloadAndSetCookie() throws Exception {
		Instant expires = Instant.parse("2026-12-08T23:16:21Z");
		AuthSessionOutcome pair = new AuthSessionOutcome("session-1", expires);
		when(loginWithGoogleUseCase.execute(any(LoginWithGoogleCommand.class))).thenReturn(pair);

		mockMvc.perform(post("/api/auth/login")
				.header("X-Device-Id", "device-1")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new LoginBody("token"))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.sessionId").doesNotExist())
			.andExpect(jsonPath("$.sessionExpiresAt").value("2026-12-08T23:16:21Z"))
			.andExpect(jsonPath("$.accessToken").doesNotExist())
			.andExpect(jsonPath("$.refreshToken").doesNotExist())
			.andExpect(cookie().exists(COOKIE))
			.andExpect(cookie().maxAge(COOKIE, -1))
			.andExpect(cookie().httpOnly(COOKIE, true))
			.andExpect(cookie().path(COOKIE, "/"));

		verify(loginWithGoogleUseCase).execute(any(LoginWithGoogleCommand.class));
	}

	@Test
	void refreshShouldReturnSessionPayloadWhenCookieAndCsrfPresent() throws Exception {
		Instant expires = Instant.parse("2026-12-08T23:16:21Z");
		AuthSessionOutcome pair = new AuthSessionOutcome("session-2", expires);
		when(refreshSessionUseCase.execute(any(RefreshSessionCommand.class))).thenReturn(pair);

		mockMvc.perform(post("/api/auth/refresh")
				.header(CSRF, "1")
				.cookie(new jakarta.servlet.http.Cookie(COOKIE, "session-2"))
				.contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.sessionId").doesNotExist())
			.andExpect(jsonPath("$.sessionExpiresAt").value("2026-12-08T23:16:21Z"))
			.andExpect(jsonPath("$.accessToken").doesNotExist())
			.andExpect(header().doesNotExist("Set-Cookie"));

		verify(refreshSessionUseCase).execute(new RefreshSessionCommand("session-2"));
	}

	@Test
	void refreshShouldRejectMissingCsrf() throws Exception {
		mockMvc.perform(post("/api/auth/refresh")
				.cookie(new jakarta.servlet.http.Cookie(COOKIE, "session-2"))
				.contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isForbidden())
			.andExpect(header().doesNotExist("Set-Cookie"))
			.andExpect(jsonPath("$.message").value("CSRF validation failed"));
	}

	@Test
	void refreshShouldRejectMissingCookieWithUnauthorized() throws Exception {
		mockMvc.perform(post("/api/auth/refresh")
				.header(CSRF, "1")
				.contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isUnauthorized())
			.andExpect(header().doesNotExist("Set-Cookie"))
			.andExpect(jsonPath("$.message").value("Authentication required"));
	}

	@Test
	void refreshShouldRejectRevokedSessionWithoutChangingCookie() throws Exception {
		when(refreshSessionUseCase.execute(new RefreshSessionCommand("revoked")))
			.thenThrow(AuthenticationFailedException.authenticationRequired("Refresh token not found"));

		mockMvc.perform(post("/api/auth/refresh")
				.header(CSRF, "1")
				.cookie(new jakarta.servlet.http.Cookie(COOKIE, "revoked")))
			.andExpect(status().isUnauthorized())
			.andExpect(header().doesNotExist("Set-Cookie"))
			.andExpect(jsonPath("$.message").value("Authentication required"));
	}

	@Test
	void logoutShouldRejectMissingCsrf() throws Exception {
		mockMvc.perform(post("/api/auth/logout")
				.cookie(new jakarta.servlet.http.Cookie(COOKIE, "session-1"))
				.contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error").value("Forbidden"))
			.andExpect(jsonPath("$.message").value("CSRF validation failed"));
	}

	@Test
	void logoutShouldClearCookieAndSucceedIdempotently() throws Exception {
		mockMvc.perform(post("/api/auth/logout")
				.header(CSRF, "1")
				.cookie(new jakarta.servlet.http.Cookie(COOKIE, "session-1"))
				.contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("Session closed successfully"))
			.andExpect(cookie().maxAge(COOKIE, 0));

		verify(logoutUseCase).execute(new LogoutCommand("session-1"));
	}

	@Test
	void logoutWithoutCookieShouldStillSucceedWhenCsrfValid() throws Exception {
		mockMvc.perform(post("/api/auth/logout")
				.header(CSRF, "1")
				.contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("Session closed successfully"));

		verify(logoutUseCase).execute(new LogoutCommand(null));
	}

	@Test
	void sessionProbeShouldReportAuthenticatedWhenSessionActive() throws Exception {
		Instant expires = Instant.parse("2026-12-08T23:16:21Z");
		mockMvc.perform(get("/api/auth/session")
				.requestAttr(SessionAuthenticationFilter.SESSION_ATTRIBUTE,
					new RefreshTokenSession("token-1", "user-1", "session-1", expires, Instant.now(), null, null)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authenticated").value(true))
			.andExpect(jsonPath("$.sessionId").doesNotExist())
			.andExpect(jsonPath("$.sessionExpiresAt").value("2026-12-08T23:16:21Z"));
	}

	@Test
	void sessionProbeShouldRejectMissingCookieWithUnauthorized() throws Exception {
		mockMvc.perform(get("/api/auth/session"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error").value("Unauthorized"))
			.andExpect(jsonPath("$.message").value("Authentication required"));
	}

	@Test
	void sessionProbeShouldRejectCookieWithoutValidatedSession() throws Exception {
		mockMvc.perform(get("/api/auth/session")
				.cookie(new jakarta.servlet.http.Cookie(COOKIE, "missing")))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.message").value("Authentication required"));
	}

	@Test
	void sessionProbeShouldRejectInvalidSessionAttribute() throws Exception {
		mockMvc.perform(get("/api/auth/session")
				.requestAttr(SessionAuthenticationFilter.SESSION_ATTRIBUTE, "not-a-session"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.message").value("Authentication required"));
	}

	@Test
	void aBlockedLoginShouldAnswerTooManyRequestsWithRetryAfter() throws Exception {
		when(loginWithGoogleUseCase.execute(any(LoginWithGoogleCommand.class)))
			.thenThrow(new LoginTemporarilyBlockedException(Duration.ofSeconds(897)));

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new LoginBody("token"))))
			.andExpect(status().isTooManyRequests())
			.andExpect(header().string("Retry-After", "897"))
			.andExpect(jsonPath("$.status").value(429))
			.andExpect(jsonPath("$.message").value("Login temporarily blocked"));
	}

	@Test
	void aDependencyOutageOnLoginShouldAnswerServiceUnavailableWithRetryAfter() throws Exception {
		when(loginWithGoogleUseCase.execute(any(LoginWithGoogleCommand.class)))
			.thenThrow(AuthDependencyUnavailableException.unavailable("Failed to verify Google id_token"));

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new LoginBody("token"))))
			.andExpect(status().isServiceUnavailable())
			.andExpect(header().string(
				"Retry-After",
				String.valueOf(AuthDependencyUnavailableException.DEFAULT_RETRY_AFTER_SECONDS)
			))
			.andExpect(jsonPath("$.status").value(503))
			.andExpect(jsonPath("$.message").value(AuthDependencyUnavailableException.CLIENT_MESSAGE))
			.andExpect(header().doesNotExist("Set-Cookie"));
	}

	@Test
	void loginShouldUseTheConnectionAddressIgnoringForwardedHeadersAndDeclaredMetadata() throws Exception {
		AuthSessionOutcome pair = new AuthSessionOutcome("session-1", Instant.now().plusSeconds(3600));
		when(loginWithGoogleUseCase.execute(any(LoginWithGoogleCommand.class))).thenReturn(pair);

		mockMvc.perform(post("/api/auth/login")
				.header("X-Forwarded-For", "10.0.0.1, 192.168.1.1")
				.header("X-Real-IP", "10.0.0.2")
				.header("User-Agent", "JUnit")
				.header("X-Device-Id", "device-" + System.nanoTime())
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new LoginBody("token"))))
			.andExpect(status().isOk());

		ArgumentCaptor<LoginWithGoogleCommand> captor = ArgumentCaptor.forClass(LoginWithGoogleCommand.class);
		verify(loginWithGoogleUseCase).execute(captor.capture());
		assertEquals(new LoginWithGoogleCommand("token", "127.0.0.1"), captor.getValue());
	}

	private record LoginBody(String idToken) {
	}
}
