package com.veterinaria.consentidos.core.config;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AllowedOriginsTest {

    @Test
    void parsesACommaSeparatedListTrimmingSpaces() {
        AllowedOrigins origins = AllowedOrigins.parse(" https://app.example.com , http://localhost:8000 ");

        assertEquals(List.of("https://app.example.com", "http://localhost:8000"), origins.values());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", " , ,"})
    void blankMeansNoOrigins(String raw) {
        assertTrue(AllowedOrigins.parse(raw).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "*",
        "ftp://app.example.com",
        "app.example.com",
        "https://app.example.com/path",
        "https://app.example.com/",
        "https://app.example.com?x=1",
        "https://user@app.example.com",
        "https://app.example.com, *"
    })
    void rejectsAnythingButExactHttpOriginsNamingTheVariable(String raw) {
        IllegalArgumentException error =
            assertThrows(IllegalArgumentException.class, () -> AllowedOrigins.parse(raw));

        assertTrue(error.getMessage().contains("CORS_ALLOWED_ORIGINS"), error.getMessage());
    }
}
