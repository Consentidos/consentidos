package com.veterinaria.consentidos.features.auth.infrastructure.config;

import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@Getter
@ConfigurationProperties(prefix = "auth.login-attempts")
public class AuthLoginAttemptProperties {

    private final int maxAttempts;
    private final long windowSeconds;
    private final long lockoutSeconds;
    private final int addressMaxAttempts;

    public AuthLoginAttemptProperties(
        @DefaultValue("3") int maxAttempts,
        @DefaultValue("120") long windowSeconds,
        @DefaultValue("900") long lockoutSeconds,
        @DefaultValue("20") int addressMaxAttempts
    ) {
        this.maxAttempts = maxAttempts > 0 ? maxAttempts : 3;
        this.windowSeconds = windowSeconds > 0 ? windowSeconds : 120L;
        this.lockoutSeconds = lockoutSeconds > 0 ? lockoutSeconds : 900L;
        this.addressMaxAttempts = addressMaxAttempts > 0 ? addressMaxAttempts : 20;
    }
}
