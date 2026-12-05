package com.veterinaria.consentidos.features.auth.presentation.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.veterinaria.consentidos.features.auth.application.command.LoginWithGoogleCommand;
import com.veterinaria.consentidos.features.auth.application.usecase.GetAuthSessionUseCase;
import com.veterinaria.consentidos.features.auth.application.usecase.LoginWithGoogleUseCase;
import com.veterinaria.consentidos.features.auth.application.usecase.LogoutUseCase;
import com.veterinaria.consentidos.features.auth.application.usecase.RefreshSessionUseCase;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthSessionOutcome;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.domain.repository.JwtTokenService;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthCsrfProperties;
import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthSessionCookieProperties;
import com.veterinaria.consentidos.features.auth.infrastructure.config.AuthTokenProperties;
import com.veterinaria.consentidos.features.auth.presentation.controller.AuthController;
import com.veterinaria.consentidos.features.auth.presentation.dto.response.AuthSessionResponseDto;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthCsrfSupport;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthSessionCookieSupport;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.net.CookieManager;
import java.net.URI;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SessionAuthenticationFlowTest {

	private final RefreshTokenSessionRepository sessionRepository = mock(RefreshTokenSessionRepository.class);
	private final AuthUserRepository userRepository = mock(AuthUserRepository.class);
	private final LoginWithGoogleUseCase loginUseCase = mock(LoginWithGoogleUseCase.class);
	private final JwtTokenService jwtTokenService = mock(JwtTokenService.class);
	private final ProtectedController protectedController = new ProtectedController();
	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		GetAuthSessionUseCase useCase = new GetAuthSessionUseCase(sessionRepository, userRepository);
		AuthSessionCookieSupport cookies = new AuthSessionCookieSupport(
			new AuthSessionCookieProperties("consentidos_session", false)
		);
		AuthCsrfSupport csrf = new AuthCsrfSupport(new AuthCsrfProperties("X-Token-CSRF", "1"));
		AuthController authController = new AuthController(
			loginUseCase,
			new RefreshSessionUseCase(
				jwtTokenService,
				sessionRepository,
				userRepository,
				new AuthTokenProperties(
					"consentidos-auth",
					"consentidos-web",
					900L,
					3600L,
					604800L,
					"",
					""
				)
			),
			mock(LogoutUseCase.class),
			cookies,
			csrf
		);
		mockMvc = MockMvcBuilders.standaloneSetup(authController, protectedController)
			.addFilters(new SessionAuthenticationFilter(useCase, cookies, csrf, new ObjectMapper()))
			.build();
		Instant now = Instant.now();
		when(sessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.of(
			new RefreshTokenSession("token-1", "user-1", "session-1", now.plusSeconds(60), now, null, null)
		));
	}

	@Test
	void sessionProbeLooksUpSessionAndActiveUserOnlyOnce() throws Exception {
		when(userRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(
			new AuthUser("user-1", "sub", "user@example.com", "User", true)
		));

		mockMvc.perform(get("/api/auth/session").cookie(sessionCookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authenticated").value(true));

		verify(sessionRepository).findActiveBySessionId("session-1");
		verify(userRepository).findActiveByUserId("user-1");
	}

	@Test
	void existingSessionIsRejectedAfterUserIsDisabledOrDeleted() throws Exception {
		AuthUser user = new AuthUser("user-1", "sub", "user@example.com", "User", true);
		when(userRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));

		mockMvc.perform(get("/api/persons").cookie(sessionCookie()))
			.andExpect(status().isOk());
		mockMvc.perform(get("/api/auth/session").cookie(sessionCookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authenticated").value(true));

		when(userRepository.findActiveByUserId("user-1")).thenReturn(Optional.empty());

		mockMvc.perform(get("/api/persons").cookie(sessionCookie()))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.message").value("Authentication required"))
			.andExpect(header().doesNotExist("Set-Cookie"));
		mockMvc.perform(get("/api/auth/session").cookie(sessionCookie()))
			.andExpect(status().isUnauthorized())
			.andExpect(header().doesNotExist("Set-Cookie"));
		assertEquals(1, protectedController.calls);

		when(userRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));
		mockMvc.perform(get("/api/persons").cookie(sessionCookie()))
			.andExpect(status().isOk());
		assertEquals(2, protectedController.calls);
	}

	@Test
	void delayedUnauthorizedResponseDoesNotEraseConcurrentLoginCookie() throws Exception {
		Instant now = Instant.now();
		AuthUser user = new AuthUser("user-1", "sub", "user@example.com", "User", true);
		when(loginUseCase.execute(any(LoginWithGoogleCommand.class)))
			.thenReturn(new AuthSessionOutcome("new-session", now.plusSeconds(3600)));
		when(sessionRepository.findActiveBySessionId("new-session")).thenReturn(Optional.of(
			new RefreshTokenSession("token-new", "user-1", "new-session", now.plusSeconds(3600), now, null, null)
		));
		when(userRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));

		MvcResult staleResponse = mockMvc.perform(get("/api/persons")
				.cookie(new Cookie("consentidos_session", "old-session")))
			.andExpect(status().isUnauthorized())
			.andReturn();
		MvcResult loginResponse = mockMvc.perform(post("/api/auth/login")
				.contentType("application/json")
				.content("{\"idToken\":\"token\"}"))
			.andExpect(status().isOk())
			.andReturn();

		URI origin = URI.create("http://localhost/");
		CookieManager browser = new CookieManager();
		browser.put(origin, Map.of("Set-Cookie", loginResponse.getResponse().getHeaders("Set-Cookie")));
		browser.put(origin, Map.of("Set-Cookie", staleResponse.getResponse().getHeaders("Set-Cookie")));

		assertNull(staleResponse.getResponse().getHeader("Set-Cookie"));
		assertEquals(1, browser.getCookieStore().get(origin).size());
		assertEquals("new-session", browser.getCookieStore().get(origin).get(0).getValue());
		mockMvc.perform(get("/api/persons").cookie(new Cookie(
				"consentidos_session", browser.getCookieStore().get(origin).get(0).getValue()
			)))
			.andExpect(status().isOk());
	}

	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void successfulRefreshDoesNotReplaceNewLoginCookieRegardlessOfResponseOrder(boolean loginArrivesFirst)
		throws Exception {
		Instant expires = Instant.now().plusSeconds(3600);
		AuthUser user = new AuthUser("user-1", "sub", "user@example.com", "User", true);
		when(userRepository.findActiveByUserId("user-1")).thenReturn(Optional.of(user));
		when(jwtTokenService.createRefreshToken(eq(user), eq("session-1"), any(String.class)))
			.thenReturn(new JwtTokenService.SignedToken("refresh-token", expires, "token-rotated"));
		when(sessionRepository.rotateBySessionId(eq("session-1"), any(RefreshTokenSession.class), eq("rotated")))
			.thenReturn(Optional.of(expires));
		when(loginUseCase.execute(any(LoginWithGoogleCommand.class)))
			.thenReturn(new AuthSessionOutcome("new-session", expires));

		MvcResult refreshResponse = mockMvc.perform(post("/api/auth/refresh")
				.cookie(sessionCookie())
				.header("X-Token-CSRF", "1"))
			.andExpect(status().isOk())
			.andExpect(header().doesNotExist("Set-Cookie"))
			.andReturn();
		AuthSessionResponseDto refreshed = new ObjectMapper().findAndRegisterModules().readValue(
			refreshResponse.getResponse().getContentAsString(), AuthSessionResponseDto.class
		);
		assertEquals(expires, refreshed.sessionExpiresAt());
		MvcResult loginResponse = mockMvc.perform(post("/api/auth/login")
				.contentType("application/json")
				.content("{\"idToken\":\"token\"}"))
			.andExpect(status().isOk())
			.andReturn();
		when(sessionRepository.findActiveBySessionId("session-1")).thenReturn(Optional.empty());
		when(sessionRepository.findActiveBySessionId("new-session")).thenReturn(Optional.of(
			new RefreshTokenSession("token-new", "user-1", "new-session", expires, Instant.now(), null, null)
		));

		URI origin = URI.create("http://localhost/");
		CookieManager browser = new CookieManager();
		MvcResult first = loginArrivesFirst ? loginResponse : refreshResponse;
		MvcResult last = loginArrivesFirst ? refreshResponse : loginResponse;
		browser.put(origin, Map.of("Set-Cookie", first.getResponse().getHeaders("Set-Cookie")));
		browser.put(origin, Map.of("Set-Cookie", last.getResponse().getHeaders("Set-Cookie")));

		assertEquals(1, browser.getCookieStore().get(origin).size());
		assertEquals("new-session", browser.getCookieStore().get(origin).get(0).getValue());
		mockMvc.perform(get("/api/persons").cookie(new Cookie(
				"consentidos_session", browser.getCookieStore().get(origin).get(0).getValue()
			)))
			.andExpect(status().isOk());
		mockMvc.perform(get("/api/persons").cookie(sessionCookie()))
			.andExpect(status().isUnauthorized());
		verify(sessionRepository).rotateBySessionId(eq("session-1"), any(RefreshTokenSession.class), eq("rotated"));
	}

	private static Cookie sessionCookie() {
		return new Cookie("consentidos_session", "session-1");
	}

	@RestController
	static class ProtectedController {
		private int calls;

		@GetMapping("/api/persons")
		String persons() {
			calls++;
			return "ok";
		}
	}
}
