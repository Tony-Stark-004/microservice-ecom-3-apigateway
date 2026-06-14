package com.ecom.apigateway.security;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.cors.CorsConfiguration;
// Reactive (WebFlux) CORS — Spring Cloud Gateway has no servlet API on classpath
// import org.springframework.web.cors.CorsConfigurationSource;          // servlet — removed
// import org.springframework.web.cors.UrlBasedCorsConfigurationSource;  // servlet — removed
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) throws Exception {
        http.cors(Customizer.withDefaults())
            .csrf(ServerHttpSecurity.CsrfSpec::disable)
            .authorizeExchange(exchange -> exchange
                // Actuator health — must be unauthenticated so the Docker healthcheck can reach it
                .pathMatchers("/actuator/health", "/actuator/health/**").permitAll()
                // Eureka dashboard — internal tooling, no JWT needed
                .pathMatchers("/eureka/**", "/eureka/main").permitAll()
                // Swagger UI + OpenAPI docs — unauthenticated access allowed
                .pathMatchers(
                    "/swagger-ui/**", "/swagger-ui.html",
                    "/v3/api-docs/**", "/v3/api-docs",
                    "/webjars/**",
                    // proxied downstream service docs (routed by GatewayConfig)
                    "/user-service/v3/api-docs",
                    "/product-service/v3/api-docs",
                    "/order-service/v3/api-docs",
                    "/fallback/**"
                ).permitAll()
                .pathMatchers("/api/products/**").hasRole("PRODUCT")
                .pathMatchers("/api/orders/**").hasRole("ORDER")
                .pathMatchers("/api/users/**").hasRole("USER")
                .anyExchange()
                .authenticated())
            .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(grantedAuthoritiesExtractor())));

        return http.build();
    }

    /* allowing cors — uses reactive UrlBasedCorsConfigurationSource (WebFlux, no servlet API) */
    @Bean
    public CorsWebFilter corsWebFilter() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of("http://localhost:5173"));
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE"));
        configuration.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return new CorsWebFilter(source);
    }

    /* converter for extracting the role */
    private Converter<Jwt, Mono<AbstractAuthenticationToken>> grantedAuthoritiesExtractor() {
        ReactiveJwtAuthenticationConverter jwtAuthenticationConverter = new ReactiveJwtAuthenticationConverter();

        jwtAuthenticationConverter.setJwtGrantedAuthoritiesConverter(jwt -> {
            List<String> roles = jwt.getClaimAsMap("resource_access")
                                    .entrySet().stream()
                                    .filter(entry -> entry.getKey().equals("oauth2-pkce"))
                                    .flatMap(entry -> ((Map<String, List<String>>) entry.getValue()).get("roles").stream())
                                    .toList();

            return Flux.fromIterable(roles).map(role -> new SimpleGrantedAuthority("ROLE_" + role));
        });

        return jwtAuthenticationConverter;
    }
}

