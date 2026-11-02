package com.veterinaria.consentidos.features.auth.infrastructure.config;

import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@Getter
@ConfigurationProperties(prefix = "auth.redis")
public class RedisAuthProperties {

    private final String host;
    private final int port;
    private final String username;
    private final String password;
    private final boolean ssl;
    private final int database;
    private final long timeoutSeconds;
    private final String keyPrefix;

    public RedisAuthProperties(
        @DefaultValue("") String host,
        @DefaultValue("6379") int port,
        @DefaultValue("") String username,
        @DefaultValue("") String password,
        @DefaultValue("true") boolean ssl,
        @DefaultValue("0") int database,
        @DefaultValue("10") long timeoutSeconds,
        @DefaultValue("consentidos:auth") String keyPrefix
    ) {
        this.host = host == null ? "" : host;
        this.port = port > 0 ? port : 6379;
        this.username = username == null ? "" : username;
        this.password = password == null ? "" : password;
        this.ssl = ssl;
        this.database = Math.max(0, database);
        this.timeoutSeconds = timeoutSeconds > 0 ? timeoutSeconds : 10L;
        this.keyPrefix = keyPrefix == null || keyPrefix.isBlank() ? "consentidos:auth" : keyPrefix;
    }
}
