package com.micultivo.cultivationapi;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@OpenAPIDefinition(info = @Info(title = "Cultivation API", version = "0.0.1-SNAPSHOT",
        description = "API for tracking personal development sessions."))
public class CultivationApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(CultivationApiApplication.class, args);
    }
}
