package com.veterinaria.consentidos.features.auth.infrastructure.config;

import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicies;
import com.veterinaria.consentidos.features.auth.domain.entity.LoginAttemptPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class LoginAttemptPolicyConfiguration {

    @Bean
    public LoginAttemptPolicy loginAttemptPolicy(AuthLoginAttemptProperties properties) {
        return new LoginAttemptPolicy(
            properties.getMaxAttempts(),
            Duration.ofSeconds(properties.getWindowSeconds()),
            Duration.ofSeconds(properties.getLockoutSeconds())
        );
    }

    @Bean
    public LoginAttemptPolicies loginAttemptPolicies(AuthLoginAttemptProperties properties) {
        Duration window = Duration.ofSeconds(properties.getWindowSeconds());
        Duration lockout = Duration.ofSeconds(properties.getLockoutSeconds());
        return new LoginAttemptPolicies(
            new LoginAttemptPolicy(properties.getAddressMaxAttempts(), window, lockout),
            new LoginAttemptPolicy(properties.getMaxAttempts(), window, lockout)
        );
    }
}
