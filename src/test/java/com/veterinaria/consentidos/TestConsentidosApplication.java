package com.veterinaria.consentidos;

import com.veterinaria.consentidos.core.config.RequiredProfileGuard;
import com.veterinaria.consentidos.support.RedisTestcontainersInitializer;
import org.springframework.boot.SpringApplication;

public class TestConsentidosApplication {

	public static void main(String[] args) {
		SpringApplication application = new SpringApplication(
			ConsentidosApplication.class,
			TestcontainersConfiguration.class
		);
		application.addListeners(new RequiredProfileGuard());
		application.addInitializers(new RedisTestcontainersInitializer());
		application.run(args);
	}

}
