package com.veterinaria.consentidos.features.auth.presentation.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.veterinaria.consentidos.features.auth.application.command.LoginWithGoogleCommand;
import com.veterinaria.consentidos.features.auth.application.command.LogoutCommand;
import com.veterinaria.consentidos.features.auth.application.command.RefreshSessionCommand;
import com.veterinaria.consentidos.features.auth.application.usecase.LoginWithGoogleUseCase;
import com.veterinaria.consentidos.features.auth.application.usecase.LogoutUseCase;
import com.veterinaria.consentidos.features.auth.application.usecase.RefreshSessionUseCase;
import com.veterinaria.consentidos.features.auth.domain.entity.TokenPair;
import com.veterinaria.consentidos.features.auth.domain.exception.LoginTemporarilyBlockedException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.Instant;
import org.mockito.ArgumentCaptor;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private LoginWithGoogleUseCase loginWithGoogleUseCase;

    @MockBean
    private RefreshSessionUseCase refreshSessionUseCase;

    @MockBean
    private LogoutUseCase logoutUseCase;

    @Test
    void loginShouldReturnTokenPayload() throws Exception {
        TokenPair pair = new TokenPair(
            "access",
            "refresh",
            Instant.now().plusSeconds(600),
            Instant.now().plusSeconds(3600),
            "Bearer",
            "session-1"
        );
        when(loginWithGoogleUseCase.execute(any(LoginWithGoogleCommand.class))).thenReturn(pair);

        mockMvc.perform(post("/api/auth/login")
                .header("X-Device-Id", "device-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LoginBody("token"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken").value("access"))
            .andExpect(jsonPath("$.refreshToken").value("refresh"))
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.sessionId").value("session-1"));

        verify(loginWithGoogleUseCase).execute(any(LoginWithGoogleCommand.class));
    }

    @Test
    void refreshShouldReturnTokenPayload() throws Exception {
        TokenPair pair = new TokenPair(
            "new-access",
            "new-refresh",
            Instant.now().plusSeconds(600),
            Instant.now().plusSeconds(3600),
            "Bearer",
            "session-2"
        );
        when(refreshSessionUseCase.execute(any(RefreshSessionCommand.class))).thenReturn(pair);

        mockMvc.perform(post("/api/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RefreshBody("refresh-token"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken").value("new-access"))
            .andExpect(jsonPath("$.refreshToken").value("new-refresh"))
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.sessionId").value("session-2"));

        verify(refreshSessionUseCase).execute(any(RefreshSessionCommand.class));
    }

    @Test
    void logoutShouldReturnSuccessMessage() throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RefreshBody("refresh-token"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value("Session closed successfully"));

        verify(logoutUseCase).execute(any(LogoutCommand.class));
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
    void loginShouldUseTheConnectionAddressIgnoringForwardedHeadersAndDeclaredMetadata() throws Exception {
        TokenPair pair = new TokenPair(
            "access",
            "refresh",
            Instant.now().plusSeconds(600),
            Instant.now().plusSeconds(3600),
            "Bearer",
            "session-1"
        );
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

    private record RefreshBody(String refreshToken) {
    }
}

