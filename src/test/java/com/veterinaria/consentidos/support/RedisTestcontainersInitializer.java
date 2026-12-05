package com.veterinaria.consentidos.support;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.lang.NonNull;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;

/**
 * Starts a Redis container for {@code @SpringBootTest} contexts that load Redis-backed auth beans.
 * Register explicitly via {@code @ContextConfiguration(initializers = ...)} on those tests —
 * do not publish globally (e.g. {@code spring.factories}), or slice tests that mock Redis ports
 * would require Docker.
 *
 * <p>The container is a JVM-wide singleton (Testcontainers singleton pattern): it must outlive
 * individual tests, so it is not closed with try-with-resources.
 */
@SuppressWarnings("resource") // GenericContainer is AutoCloseable; lifecycle is JVM-wide by design
public class RedisTestcontainersInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

	private static final GenericContainer<?> REDIS = newRedisContainer();
	private static final IllegalStateException START_FAILURE = startFailureOrNull();

	private static GenericContainer<?> newRedisContainer() {
		return new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
			.withExposedPorts(6379);
	}

	private static IllegalStateException startFailureOrNull() {
		try {
			RedisTestcontainersInitializer.REDIS.start();
			return null;
		} catch (RuntimeException ex) {
			return new IllegalStateException(
				"Docker Redis is required for tests (auth sessions are Redis-only)",
				ex
			);
		}
	}

	@Override
	public void initialize(@NonNull ConfigurableApplicationContext applicationContext) {
		if (START_FAILURE != null) {
			throw START_FAILURE;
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
