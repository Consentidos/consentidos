package com.veterinaria.consentidos.features.auth.presentation.controller;

import com.veterinaria.consentidos.features.auth.application.command.LoginWithGoogleCommand;
import com.veterinaria.consentidos.features.auth.application.command.LogoutCommand;
import com.veterinaria.consentidos.features.auth.application.command.RefreshSessionCommand;
import com.veterinaria.consentidos.features.auth.application.usecase.GetAuthSessionUseCase;
import com.veterinaria.consentidos.features.auth.application.usecase.LoginWithGoogleUseCase;
import com.veterinaria.consentidos.features.auth.application.usecase.LogoutUseCase;
import com.veterinaria.consentidos.features.auth.application.usecase.RefreshSessionUseCase;
import com.veterinaria.consentidos.features.auth.domain.entity.AuthSessionOutcome;
import com.veterinaria.consentidos.features.auth.presentation.dto.request.LoginRequestDto;
import com.veterinaria.consentidos.features.auth.presentation.dto.response.AuthSessionProbeResponseDto;
import com.veterinaria.consentidos.features.auth.presentation.dto.response.AuthSessionResponseDto;
import com.veterinaria.consentidos.features.auth.presentation.dto.response.LogoutResponseDto;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthCsrfSupport;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthSessionCookieSupport;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final LoginWithGoogleUseCase loginWithGoogleUseCase;
	private final RefreshSessionUseCase refreshSessionUseCase;
	private final LogoutUseCase logoutUseCase;
	private final GetAuthSessionUseCase getAuthSessionUseCase;
	private final AuthSessionCookieSupport sessionCookieSupport;
	private final AuthCsrfSupport csrfSupport;

	public AuthController(
		LoginWithGoogleUseCase loginWithGoogleUseCase,
		RefreshSessionUseCase refreshSessionUseCase,
		LogoutUseCase logoutUseCase,
		GetAuthSessionUseCase getAuthSessionUseCase,
		AuthSessionCookieSupport sessionCookieSupport,
		AuthCsrfSupport csrfSupport
	) {
		this.loginWithGoogleUseCase = loginWithGoogleUseCase;
		this.refreshSessionUseCase = refreshSessionUseCase;
		this.logoutUseCase = logoutUseCase;
		this.getAuthSessionUseCase = getAuthSessionUseCase;
		this.sessionCookieSupport = sessionCookieSupport;
		this.csrfSupport = csrfSupport;
	}

	@PostMapping("/login")
	public AuthSessionResponseDto login(
		@Valid @RequestBody LoginRequestDto request,
		HttpServletRequest servletRequest,
		HttpServletResponse servletResponse
	) {
		AuthSessionOutcome session = loginWithGoogleUseCase.execute(new LoginWithGoogleCommand(
			request.idToken(),
			extractClientIp(servletRequest)
		));
		sessionCookieSupport.write(servletResponse, session.sessionId(), session.sessionExpiresAt());
		return toSessionResponse(session);
	}

	@PostMapping("/refresh")
	public AuthSessionResponseDto refresh(
		HttpServletRequest servletRequest,
		HttpServletResponse servletResponse
	) {
		csrfSupport.requireValid(servletRequest);
		String sessionId = sessionCookieSupport.read(servletRequest)
			.orElseThrow(() -> new SecurityException("Refresh token not found"));
		AuthSessionOutcome session = refreshSessionUseCase.execute(new RefreshSessionCommand(sessionId));
		sessionCookieSupport.write(servletResponse, session.sessionId(), session.sessionExpiresAt());
		return toSessionResponse(session);
	}

	@PostMapping("/logout")
	public LogoutResponseDto logout(
		HttpServletRequest servletRequest,
		HttpServletResponse servletResponse
	) {
		csrfSupport.requireValid(servletRequest);
		String sessionId = sessionCookieSupport.read(servletRequest).orElse(null);
		logoutUseCase.execute(new LogoutCommand(sessionId));
		sessionCookieSupport.clear(servletResponse);
		return new LogoutResponseDto("Session closed successfully");
	}

	@GetMapping("/session")
	public AuthSessionProbeResponseDto session(HttpServletRequest servletRequest) {
		String sessionId = sessionCookieSupport.read(servletRequest)
			.orElseThrow(() -> new SecurityException("Authentication required"));
		return getAuthSessionUseCase.execute(sessionId)
			.map(active -> AuthSessionProbeResponseDto.of(active.sessionId(), active.expiresAt()))
			.orElseThrow(() -> new SecurityException("Authentication required"));
	}

	private AuthSessionResponseDto toSessionResponse(AuthSessionOutcome session) {
		return new AuthSessionResponseDto(session.sessionId(), session.sessionExpiresAt());
	}

	// The container resolves this address; forwarded headers count only for proxies the
	// deployment lists as trusted (server.tomcat.remoteip.internal-proxies).
	private String extractClientIp(HttpServletRequest request) {
		String clientIp = request.getRemoteAddr();
		return clientIp == null || clientIp.isBlank() ? "unknown-ip" : clientIp;
	}
}
