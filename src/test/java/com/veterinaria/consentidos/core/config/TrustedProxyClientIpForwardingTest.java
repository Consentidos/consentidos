package com.veterinaria.consentidos.core.config;

import com.veterinaria.consentidos.support.RedisTestcontainersInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ContextConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** With a configured trusted proxy, only the hops it appended are believed. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "server.forward-headers-strategy=native",
        "server.tomcat.remoteip.internal-proxies=127[.]0[.]0[.]1"
    }
)
@ContextConfiguration(initializers = RedisTestcontainersInitializer.class)
@Import(EchoClientIpController.class)
class TrustedProxyClientIpForwardingTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Test
    void shouldTakeTheClientAddressAppendedByTheTrustedProxy() {
        assertEquals("203.0.113.9", ClientIpForwardingTest.clientIpSeenBy(rest, port, "203.0.113.9"));
    }

    @Test
    void shouldNotBelieveAnAddressTheClientPutBeforeTheTrustedProxyHop() {
        assertEquals(
            "203.0.113.9", ClientIpForwardingTest.clientIpSeenBy(rest, port, "198.51.100.1, 203.0.113.9")
        );
    }
}
