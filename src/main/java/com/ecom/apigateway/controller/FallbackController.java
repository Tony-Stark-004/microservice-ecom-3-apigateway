package com.ecom.apigateway.controller;

import java.util.Collections;
import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Circuit Breaker Fallbacks",
        description = "Fallback endpoints invoked by the Resilience4j circuit breaker when a downstream service is unavailable.")
@RestController
public class FallbackController {

    @Operation(summary = "Product service fallback",
            description = "Called by the circuit breaker when Product Service is down or timing out.")
    @ApiResponses({
        @ApiResponse(responseCode = "503", description = "Product Service unavailable",
                content = @Content(array = @ArraySchema(schema = @Schema(implementation = String.class))))
    })
    @RequestMapping("/fallback/products")
    public ResponseEntity<List<String>> productsFallback() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Collections.singletonList("Product service is unavailable, please try again later"));
    }

    @Operation(summary = "User service fallback",
            description = "Called by the circuit breaker when User Service is down or timing out.")
    @ApiResponses({
        @ApiResponse(responseCode = "503", description = "User Service unavailable",
                content = @Content(array = @ArraySchema(schema = @Schema(implementation = String.class))))
    })
    @RequestMapping("/fallback/users")
    public ResponseEntity<List<String>> usersFallback() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Collections.singletonList("User service is unavailable, please try again later"));
    }

    @Operation(summary = "Order service fallback",
            description = "Called by the circuit breaker when Order Service is down or timing out.")
    @ApiResponses({
        @ApiResponse(responseCode = "503", description = "Order Service unavailable",
                content = @Content(array = @ArraySchema(schema = @Schema(implementation = String.class))))
    })
    @RequestMapping("/fallback/orders")
    public ResponseEntity<List<String>> ordersFallback() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Collections.singletonList("Order service is unavailable, please try again later"));
    }
}
