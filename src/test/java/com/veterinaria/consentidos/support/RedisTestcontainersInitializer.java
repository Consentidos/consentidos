package com.veterinaria.consentidos.support;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.lang.NonNull;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;

/**
 * Starts a Redis container for SpringBootTest contexts so auth session beans can connect
 * without an in-memory fallback.
 */
public class RedisTestcontainersInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

	@SuppressWarnings("resource") // shared for the whole JVM test run; stopped with the JVM
	private static final GenericContainer<?> REDIS;
	private static final IllegalStateException START_FAILURE;

	static {
		GenericContainer<?> container = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
			.withExposedPorts(6379);
		IllegalStateException failure = null;
		try {
			container.start();
		} catch (Throwable ex) {
			failure = new IllegalStateException(
				"Docker Redis is required for tests (auth sessions are Redis-only)",
				ex
			);
			container = null;
		}
		REDIS = container;
		START_FAILURE = failure;
	}

	@Override
	public void initialize(@NonNull ConfigurableApplicationContext applicationContext) {
		if (START_FAILURE != null || REDIS == null) {
			throw START_FAILURE != null
				? START_FAILURE
				: new IllegalStateException("Docker Redis is required for tests (auth sessions are Redis-only)");
		}
		applicationContext.getEnvironment().getPropertySources().addFirst(
			new MapPropertySource(
				"redis-testcontainers",
				Map.of(
					"auth.redis.host", REDIS.getHost(),
					"auth.redis.port", String.valueOf(REDIS.getMappedPort(6379)),
					"auth.redis.ssl", "false",
					"auth.redis.username", "",
					"auth.redis.password", "",
					"auth.redis.key-prefix", "consentidos:auth:test"
				)
			)
		);
	}
}
