package com.ecom.apigateway.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("API Gateway")
                        .description("""
                                Single entry point for all external traffic. \
                                Handles JWT validation (Keycloak), rate limiting (Redis), \
                                circuit breaking (Resilience4j), and routing to downstream \
                                microservices via Eureka service discovery.

                                **Downstream service docs are aggregated below** — \
                                select a service from the definition dropdown.
                                """)
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("Aditya Kumar")
                                .email("shahaditya292@gmail.com")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .name("bearerAuth")
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("JWT access token issued by Keycloak. "
                                        + "Obtain via: POST http://localhost:8080/realms/ecom-app"
                                        + "/protocol/openid-connect/token")));
    }
}
