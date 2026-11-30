package com.veterinaria.consentidos;

import com.veterinaria.consentidos.core.config.RequiredProfileGuard;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ConsentidosApplication {

	public static void main(String[] args) {
		SpringApplication application = new SpringApplication(ConsentidosApplication.class);
		application.addListeners(new RequiredProfileGuard());
		application.run(args);
	}

}
