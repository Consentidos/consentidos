package com.veterinaria.consentidos.core.config;

import com.veterinaria.consentidos.support.RedisTestcontainersInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ContextConfiguration(initializers = RedisTestcontainersInitializer.class)
@AutoConfigureMockMvc
@TestPropertySource(locations = "file:src/main/resources/application.properties")
class ApiHealthEndpointTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void apiHealthReturnsOnlyTheGlobalStatus() throws Exception {
        mockMvc.perform(get("/api/health"))
            .andExpect(status().isOk())
            .andExpect(content().string("{\"status\":\"UP\"}"));
    }
}
