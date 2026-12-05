package com.veterinaria.consentidos.core.config;

import com.veterinaria.consentidos.support.RedisTestcontainersInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ContextConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Without a configured trusted proxy the caller's own headers must never choose its address. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ContextConfiguration(initializers = RedisTestcontainersInitializer.class)
@Import(EchoClientIpController.class)
class ClientIpForwardingTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    static String clientIpSeenBy(TestRestTemplate rest, int port, String forwardedFor) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Forwarded-For", forwardedFor);
        headers.set("X-Real-IP", forwardedFor);
        return rest.exchange(
            "http://127.0.0.1:" + port + "/test/client-ip", HttpMethod.GET, new HttpEntity<>(headers), String.class
        ).getBody();
    }

    @Test
    void shouldIgnoreForwardedHeadersByDefault() {
        assertEquals("127.0.0.1", clientIpSeenBy(rest, port, "203.0.113.9"));
    }
}
