package com.ecom.apigateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

import reactor.core.publisher.Mono;

/* Java based routing -> earlier we have done in gateway-service.yml and because java based routing giving us more logical flexibility we migrate from gateway-service.yml */
@Configuration
public class GatewayConfig {

        /* redis rate limiter */
        @Bean
        public RedisRateLimiter redisRateLimiter() {
                return new RedisRateLimiter(10, 20, 1);
        }

        /* key resolver */
        @Bean
        public KeyResolver hostNamKeyResolver() {
                return exchange -> Mono.just(exchange.getRequest().getRemoteAddress().getHostName());
        }

        @Bean
        public RouteLocator customRouteLocator(RouteLocatorBuilder builder) {
                return builder.routes()
                                .route("product-service", r -> r
                                                .path("/api/products/**")
                                                // .path("/products/**")
                                                // .filters(f -> f.rewritePath("/products(?<segment>/?.*)",
                                                // "/api/products${segment}"))
                                                .filters(f -> f.retry(retryConfig -> retryConfig.setRetries(3).setMethods(HttpMethod.GET))
                                                                .requestRateLimiter(config -> config.setRateLimiter(redisRateLimiter()).setKeyResolver(hostNamKeyResolver()))
                                                                .circuitBreaker(config -> config.setName("productBreaker").setFallbackUri("forward:/fallback/products")))
                                                .uri("lb://product-service"))

                                .route("user-service", r -> r
                                                .path("/api/users/**")
                                                // .path("/users/**")
                                                // .filters(f -> f.rewritePath("/users(?<segment>/?.*)",
                                                // "/api/users${segment}"))
                                                .filters(f -> f.circuitBreaker(config -> config.setName("userBreaker")
                                                                .setFallbackUri("forward:/fallback/users")))
                                                .uri("lb://user-service"))

                                .route("order-service", r -> r
                                                .path("/api/orders/**", "/api/carts/**")
                                                // Order-service manages its own resilience internally (@Retry, @CircuitBreaker).
                                                // No gateway-level circuit breaker needed — just proxy the response.
                                                .uri("lb://order-service"))

                                .route("servicediscovery", r -> r
                                                .path("/eureka/main")
                                                .filters(f -> f.setPath("/"))
                                                .uri("http://servicediscovery:8061"))  // container name, not localhost

                                .route("servicediscovery-static", r -> r
                                                .path("/eureka/**")
                                                .uri("http://servicediscovery:8061"))  // container name, not localhost

                                // ── Swagger / OpenAPI doc proxies ──────────────────────────────
                                // The gateway's Swagger UI aggregates all service docs.
                                // These routes forward /service-name/v3/api-docs → the actual service.
                                .route("user-service-docs", r -> r
                                                .path("/user-service/v3/api-docs")
                                                .filters(f -> f.rewritePath("/user-service(?<segment>/?.*)", "${segment}"))
                                                .uri("lb://user-service"))

                                .route("product-service-docs", r -> r
                                                .path("/product-service/v3/api-docs")
                                                .filters(f -> f.rewritePath("/product-service(?<segment>/?.*)", "${segment}"))
                                                .uri("lb://product-service"))

                                .route("order-service-docs", r -> r
                                                .path("/order-service/v3/api-docs")
                                                .filters(f -> f.rewritePath("/order-service(?<segment>/?.*)", "${segment}"))
                                                .uri("lb://order-service"))

                                .build();
        }
}
