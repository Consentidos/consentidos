package com.veterinaria.consentidos;

import com.veterinaria.consentidos.support.RedisTestcontainersInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ContextConfiguration;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@ContextConfiguration(initializers = RedisTestcontainersInitializer.class)
class ConsentidosApplicationTests {

	@Test
	void contextLoads() {
	}

}
