package com.veterinaria.consentidos.core.middleware;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.context.request.WebRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SafeErrorPathTest {

	@Mock
	private WebRequest webRequest;

	@Test
	void should_sanitizePath_againstScriptAndQueryPayloads() {
		when(webRequest.getDescription(false))
			.thenReturn("uri=/api/auth/login<script>alert(1)</script>?x=<img>");

		assertEquals("/api/auth/login", SafeErrorPath.from(webRequest));
		assertEquals("/api/auth/login", SafeErrorPath.raw(webRequest));
	}

	@Test
	void should_returnEmptyPath_when_descriptionBlank() {
		when(webRequest.getDescription(false)).thenReturn("   ");

		assertEquals("", SafeErrorPath.from(webRequest));
		assertEquals("", SafeErrorPath.raw(webRequest));
	}

	@Test
	void should_acceptDescriptionWithoutUriPrefix() {
		when(webRequest.getDescription(false)).thenReturn("/api/auth/refresh");

		assertEquals("/api/auth/refresh", SafeErrorPath.from(webRequest));
	}

	@Test
	void should_truncatePath_atMaxSafeLength() {
		when(webRequest.getDescription(false)).thenReturn("uri=/" + "a".repeat(300));

		String path = SafeErrorPath.from(webRequest);

		assertEquals(256, path.length());
		assertEquals("/" + "a".repeat(255), path);
	}

	@Test
	void should_stopAtAmpersandWithoutGluingRemainder() {
		when(webRequest.getDescription(false)).thenReturn("uri=/api/a&b");

		assertEquals("/api/a", SafeErrorPath.raw(webRequest));
	}
}
