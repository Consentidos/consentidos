package com.veterinaria.consentidos.core.config;

import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;

/**
 * Stops the startup before any bean exists when the deployment did not choose a profile, so a
 * forgotten variable fails with a clear message instead of silently picking in-memory storage or
 * failing later on an unrelated Redis or datasource error.
 */
public class RequiredProfileGuard implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {

    static final String MESSAGE =
        "SPRING_PROFILES_ACTIVE is required (use \"local\" for in-memory development or \"dev\")";

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
        if (event.getEnvironment().getActiveProfiles().length == 0) {
            throw new IllegalStateException(MESSAGE);
        }
    }
}
