package com.veterinaria.consentidos.core.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultBootstrapContext;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RequiredProfileGuardTest {

    private static final String EXPECTED_MESSAGE =
        "SPRING_PROFILES_ACTIVE is required (use \"local\" for in-memory development or \"dev\")";

    private static ApplicationEnvironmentPreparedEvent startingWith(String... activeProfiles) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(activeProfiles);
        return new ApplicationEnvironmentPreparedEvent(
            new DefaultBootstrapContext(), new SpringApplication(), new String[0], environment
        );
    }

    @Test
    void shouldStopTheStartupWhenNoProfileIsActive() {
        IllegalStateException error = assertThrows(
            IllegalStateException.class, () -> new RequiredProfileGuard().onApplicationEvent(startingWith())
        );

        assertEquals(EXPECTED_MESSAGE, error.getMessage());
    }

    @Test
    void shouldLetTheStartupContinueWithAnExplicitProfile() {
        assertDoesNotThrow(() -> new RequiredProfileGuard().onApplicationEvent(startingWith("local")));
        assertDoesNotThrow(() -> new RequiredProfileGuard().onApplicationEvent(startingWith("dev", "extra")));
    }
}
