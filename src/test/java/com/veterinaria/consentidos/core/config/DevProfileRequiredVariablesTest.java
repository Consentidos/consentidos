package com.veterinaria.consentidos.core.config;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.ResourcePropertySource;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The deployed profile must not fall back to a local database: a missing variable fails
 * startup with a message that names it (FR-024).
 */
class DevProfileRequiredVariablesTest {

    @ParameterizedTest
    @CsvSource({
        "spring.datasource.url, SPRING_DATASOURCE_URL",
        "spring.datasource.username, SPRING_DATASOURCE_USERNAME",
        "spring.datasource.password, SPRING_DATASOURCE_PASSWORD"
    })
    void missingDatasourceVariableIsNamed(String property, String variable) throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().addLast(
            new ResourcePropertySource(new FileSystemResource("src/main/resources/application-dev.properties")));

        IllegalArgumentException error = assertThrows(
            IllegalArgumentException.class, () -> environment.getProperty(property));

        assertTrue(error.getMessage().contains(variable), error.getMessage());
    }
}
