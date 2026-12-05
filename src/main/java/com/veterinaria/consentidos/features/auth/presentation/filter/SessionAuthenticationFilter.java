package com.veterinaria.consentidos.features.auth.presentation.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.veterinaria.consentidos.features.auth.application.usecase.GetAuthSessionUseCase;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthDependencyUnavailableException;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthCsrfSupport;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthCsrfSupport.CsrfValidationException;
import com.veterinaria.consentidos.features.auth.presentation.support.AuthSessionCookieSupport;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Protects {@code /api/**} with the opaque session cookie; requires CSRF on mutating methods.
 * Registered via
 * {@link com.veterinaria.consentidos.features.auth.infrastructure.config.AuthSessionFilterConfiguration}
 * so {@code @WebMvcTest} slices do not pick it up unless imported.
 */
public class SessionAuthenticationFilter extends OncePerRequestFilter {

	public static final String SESSION_ATTRIBUTE = "consentidos.auth.session";

	/** Health, login, and auth mutations that enforce cookie/CSRF inside AuthController. */
	private static final Set<String> SKIP_EXACT = Set.of(
		"/api/health",
		"/api/auth/login",
		"/api/auth/refresh",
		"/api/auth/logout"
	);

	private final GetAuthSessionUseCase getAuthSessionUseCase;
	private final AuthSessionCookieSupport sessionCookieSupport;
	private final AuthCsrfSupport csrfSupport;
	private final ObjectMapper objectMapper;

	public SessionAuthenticationFilter(
		GetAuthSessionUseCase getAuthSessionUseCase,
		AuthSessionCookieSupport sessionCookieSupport,
		AuthCsrfSupport csrfSupport,
		ObjectMapper objectMapper
	) {
		this.getAuthSessionUseCase = getAuthSessionUseCase;
		this.sessionCookieSupport = sessionCookieSupport;
		this.csrfSupport = csrfSupport;
		this.objectMapper = objectMapper;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		if (HttpMethod.OPTIONS.matches(request.getMethod())) {
			return true;
		}
		String path = request.getRequestURI();
		return SKIP_EXACT.contains(path);
	}

	@Override
	protected void doFilterInternal(
		@NonNull HttpServletRequest request,
		@NonNull HttpServletResponse response,
		@NonNull FilterChain filterChain
	) throws ServletException, IOException {
		Optional<String> sessionId = sessionCookieSupport.read(request);
		if (sessionId.isEmpty()) {
			writeError(response, request, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized", "Authentication required");
			return;
		}

		Optional<RefreshTokenSession> session;
		try {
			session = getAuthSessionUseCase.execute(sessionId.get());
		} catch (AuthDependencyUnavailableException ex) {
			writeDependencyUnavailable(response, request, ex);
			return;
		} catch (RuntimeException ex) {
			if (!isInfrastructureFailure(ex)) {
				throw ex;
			}
			writeDependencyUnavailable(
				response,
				request,
				AuthDependencyUnavailableException.unavailable("Session lookup unavailable", ex)
			);
			return;
		}
		if (session.isEmpty()) {
			writeError(response, request, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized", "Authentication required");
			return;
		}

		if (isMutating(request.getMethod())) {
			try {
				csrfSupport.requireValid(request);
			} catch (CsrfValidationException ex) {
				writeError(response, request, HttpServletResponse.SC_FORBIDDEN, "Forbidden", ex.getMessage());
				return;
			}
		}

		request.setAttribute(SESSION_ATTRIBUTE, session.get());
		filterChain.doFilter(request, response);
	}

	private static boolean isMutating(String method) {
		return HttpMethod.POST.matches(method)
			|| HttpMethod.PUT.matches(method)
			|| HttpMethod.PATCH.matches(method)
			|| HttpMethod.DELETE.matches(method);
	}

	private void writeDependencyUnavailable(
		HttpServletResponse response,
		HttpServletRequest request,
		AuthDependencyUnavailableException ex
	) throws IOException {
		response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(ex.retryAfterSeconds()));
		writeError(
			response,
			request,
			HttpServletResponse.SC_SERVICE_UNAVAILABLE,
			"Service Unavailable",
			AuthDependencyUnavailableException.CLIENT_MESSAGE
		);
	}

	private void writeError(
		HttpServletResponse response,
		HttpServletRequest request,
		int status,
		String error,
		String message
	) throws IOException {
		response.setStatus(status);
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		Map<String, Object> body = new HashMap<>();
		body.put("timestamp", LocalDateTime.now(ZoneId.systemDefault()).toString());
		body.put("status", status);
		body.put("error", error);
		body.put("message", message);
		body.put("path", request.getRequestURI());
		objectMapper.writeValue(response.getOutputStream(), body);
	}

	private static boolean isInfrastructureFailure(Throwable ex) {
		for (Throwable current = ex; current != null; current = current.getCause()) {
			String name = current.getClass().getName();
			if (name.startsWith("io.lettuce.")
				|| name.contains("Redis")
				|| name.startsWith("org.springframework.dao.")
				|| name.startsWith("org.hibernate.")
				|| name.startsWith("jakarta.persistence.")
				|| name.startsWith("java.sql.")) {
				return true;
			}
		}
		return false;
	}
}
