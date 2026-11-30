package com.veterinaria.consentidos.core.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Test-only endpoint that reports the address the servlet container resolved for the caller. */
@RestController
class EchoClientIpController {

    @GetMapping("/api/test/client-ip")
    String clientIp(HttpServletRequest request) {
        return request.getRemoteAddr();
    }
}
