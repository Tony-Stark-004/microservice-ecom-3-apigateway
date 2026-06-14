# API Gateway

> Single entry point for all external traffic.  
> Handles routing, JWT authentication, rate limiting, and circuit breaking — so downstream services don't have to.

---

## Why This Service Exists

Without a gateway, every client (browser, mobile app, Postman) would need to know the address of every microservice, and every service would need to implement auth, rate limiting, and logging independently.

**The API Gateway solves this by:**
- Being the **one URL** clients talk to (`http://localhost:8080`)
- **Validating JWT tokens** (issued by Keycloak) before requests ever reach downstream services
- **Routing** requests to the right service by path
- **Rate limiting** to prevent abuse (backed by Redis)
- **Circuit breaking** so a failing service doesn't cascade into a full outage

---

## Role in the System

```
                     Internet / Client
                           │
                           ▼
              ┌─────────────────────────┐
              │    API GATEWAY  :8080   │
              │                         │
              │  1. Validate JWT        │◄── Keycloak :8443
              │  2. Rate limit (Redis)  │◄── Redis
              │  3. Circuit break       │
              │  4. Route via Eureka    │◄── Eureka :8061
              └──────────┬──────────────┘
                         │
          ┌──────────────┼──────────────────┐
          ▼              ▼                  ▼
    /users/**      /products/**    /orders/** /carts/**
   User Svc :8082  Product Svc :8081  Order Svc :8083
```

---

## Tech Stack

| Package | Purpose | Why This Choice |
|---|---|---|
| `spring-cloud-starter-gateway-server-webflux` | Reactive HTTP gateway — routes, filters, predicates | WebFlux (non-blocking/reactive) handles high concurrency efficiently; built for this use case in Spring Cloud |
| `spring-boot-starter-security-oauth2-resource-server` | Validates JWT tokens issued by Keycloak | Handles token verification (signature, expiry, issuer) automatically — one security config protects all routes |
| `spring-cloud-starter-netflix-eureka-client` | Discovers downstream services by name | Enables `lb://user-service` routing — no hardcoded IPs, automatic load balancing |
| `spring-boot-starter-data-redis-reactive` | Redis-backed rate limiter | Persistent, distributed rate limiting; survives gateway restarts |
| `spring-cloud-starter-circuitbreaker-reactor-resilience4j` | Circuit breaker on downstream calls | If a service is down, gateway returns a fallback response instead of hanging |
| `spring-cloud-starter-config` | Fetches route config + Keycloak issuer-uri from Config Server | Keeps all URLs and security config centralised |
| `micrometer-tracing-bridge-brave` + `zipkin-reporter-brave` | Injects trace headers into forwarded requests | Every request gets a `traceId` — visible in Zipkin across all downstream service calls |

---

## Request Flow

```
Client sends:
  GET /products/123
  Authorization: Bearer eyJhbGciOiJSUzI1...

                    │
                    ▼
          JwtAuthFilter runs
          ├── validates signature against Keycloak JWKS
          ├── checks expiry
          ├── checks issuer = http://keycloak:8080/realms/ecom-app
          └── if valid → forward; if not → 401

                    │
                    ▼
          LoggingFilter logs request details + traceId

                    │
                    ▼
          Rate limiter checks Redis
          └── too many requests? → 429 Too Many Requests

                    │
                    ▼
          Circuit breaker checks ecomBreaker state
          └── open? → FallbackController returns 503

                    │
                    ▼
          Route matched: /products/** → lb://product-service
          Eureka lookup → product-service container IP
          Request forwarded
```

---

## API Documentation (Swagger UI)

The gateway hosts a **unified Swagger UI** that aggregates docs from all downstream services. You only need one tab.

| URL | Description |
|---|---|
| `http://localhost:8080/swagger-ui/index.html` | Unified Swagger UI — use the **definition dropdown** to switch between services |
| `http://localhost:8080/v3/api-docs` | Gateway's own OpenAPI spec |
| `http://localhost:8080/user-service/v3/api-docs` | User Service spec (proxied) |
| `http://localhost:8080/product-service/v3/api-docs` | Product Service spec (proxied) |
| `http://localhost:8080/order-service/v3/api-docs` | Order Service spec (proxied) |

> **Publicly accessible** (no JWT required): Swagger UI paths, `/actuator/health`, `/eureka/**`, `/fallback/**`.  
> All other paths enforce JWT validation.

---

## Routes

Configured in `GatewayConfig.java` with Eureka load-balanced URIs:

| Path Pattern | Forwards To | Service |
|---|---|---|
| `/api/users/**` | `lb://user-service` | User Service :8082 |
| `/api/products/**` | `lb://product-service` | Product Service :8081 |
| `/api/orders/**` | `lb://order-service` | Order Service :8083 |
| `/api/carts/**` | `lb://order-service` | Order Service :8083 |
| `/eureka/main` | `http://servicediscovery:8061/` | Eureka dashboard |
| `/eureka/**` | `http://servicediscovery:8061` | Eureka static assets |
| `/user-service/v3/api-docs` | `lb://user-service` | Swagger doc proxy |
| `/product-service/v3/api-docs` | `lb://product-service` | Swagger doc proxy |
| `/order-service/v3/api-docs` | `lb://order-service` | Swagger doc proxy |

---

## Security — JWT Flow

```
1. User logs in via Keycloak:
   POST http://keycloak:8080/realms/ecom-app/protocol/openid-connect/token

2. Keycloak returns access_token (JWT)

3. Client attaches token to every request:
   Authorization: Bearer <token>

4. Gateway validates token:
   - Fetches public key from Keycloak JWKS endpoint
   - Verifies RS256 signature
   - Verifies issuer-uri = http://keycloak:8080/realms/ecom-app
   - Verifies not expired

5. Valid → request forwarded to downstream service
   Invalid → 401 Unauthorized returned immediately
```

---

## Circuit Breaker Configuration

```yaml
resilience4j:
  circuitbreaker:
    instances:
      ecomBreaker:
        slidingWindowSize: 10          # track last 10 calls
        failureRateThreshold: 50       # open if >50% fail
        waitDurationInOpenState: 5s    # wait 5s before trying again
        minimumNumberOfCalls: 5        # need at least 5 calls to evaluate
```

When open → `/fallback` endpoint is called (returns a friendly error message).

---

## Environment Variables

| Variable | Description |
|---|---|
| `SPRING_CONFIG_IMPORT` | Config Server URL (e.g. `optional:configserver:http://configserver:8079`) |
| `SPRING_DATA_REDIS_HOST` | Redis host for rate limiter |
| `SPRING_DATA_REDIS_PORT` | Redis port (default: 6379) |

Keycloak issuer-uri and Eureka URL come from Config Server (`gateway-service.yml`).

---

## Getting Started

### Workspace Layout

Clone **all repos into the same parent folder** — the deploy repo's `docker-compose.yml` and override file use relative paths between siblings.

```
ecom/                        ← create this folder, clone everything inside
├── ecom-deploy/             ← orchestration hub (docker-compose, Jenkins, observability)
├── configserver/
├── servicediscovery/
├── user/
├── product/
├── order/
├── notification/
└── apigateway/              ← YOU ARE HERE  ✦
```

### Step 1 — Clone all repos

```bash
mkdir ecom && cd ecom

git clone https://github.com/<you>/microservice-ecom-0-deploy.git        ecom-deploy
git clone https://github.com/<you>/microservice-ecom-1-configserver.git  configserver
git clone https://github.com/<you>/microservice-ecom-2-servicediscovery.git servicediscovery
git clone https://github.com/<you>/microservice-ecom-3-apigateway.git    apigateway
git clone https://github.com/<you>/microservice-ecom-4-user.git          user
git clone https://github.com/<you>/microservice-ecom-5-product.git       product
git clone https://github.com/<you>/microservice-ecom-6-order.git         order
git clone https://github.com/<you>/microservice-ecom-7-notification.git  notification
```

### Step 2 — Run the full stack (recommended)

The easiest way is to run everything via Docker Compose from `ecom-deploy/`:

```bash
cd ecom-deploy
cp .env.example .env        # fill in all <REQUIRED> values
docker compose up --build   # builds all 7 service images from source
```

See `ecom-deploy/README.md` for the complete step-by-step guide including Keycloak setup.

---

### Run API Gateway standalone (without Docker)

#### Step 3 — Set up environment

```bash
cd apigateway
cp .env.example .env
```

Edit `.env` and fill in:

| Variable | Value |
|---|---|
| `SPRING_CONFIG_IMPORT` | `optional:configserver:http://localhost:8079` |
| `SPRING_DATA_REDIS_HOST` | `localhost` |
| `SPRING_DATA_REDIS_PORT` | `6379` |

Keycloak `issuer-uri` and Eureka URL come automatically from Config Server (`gateway-service.yml`).

#### Step 4 — Prerequisites (start in this order)

| # | Service | How to start |
|---|---|---|
| 1 | RabbitMQ | `docker run -d --name rabbitmq -p 5672:5672 rabbitmq:3-management` |
| 2 | Redis | `docker run -d --name redis -p 6379:6379 redis:7-alpine` |
| 3 | Keycloak | `docker run -d --name keycloak -p 8443:8080 -e KEYCLOAK_ADMIN=admin -e KEYCLOAK_ADMIN_PASSWORD=admin quay.io/keycloak/keycloak:24.0 start-dev` |
| 4 | Config Server | `cd ../configserver && ./mvnw spring-boot:run` |
| 5 | Service Discovery | `cd ../servicediscovery && ./mvnw spring-boot:run` |

#### Step 5 — Start API Gateway

```bash
./mvnw spring-boot:run
```

#### Step 6 — Test it

```bash
# Should return 401 — no JWT
curl http://localhost:8080/api/products

# Get a JWT from Keycloak and call through the gateway
TOKEN=$(curl -s -X POST http://localhost:8443/realms/ecom-app/protocol/openid-connect/token \
  -d "client_id=ecom-frontend&username=testuser&password=testpass&grant_type=password" \
  | jq -r .access_token)

curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/products

# Swagger UI (no JWT needed)
open http://localhost:8080/swagger-ui/index.html
```

---

## Port

| Port | Purpose |
|---|---|
| `8080` | HTTP — all client-facing traffic enters here |

---

## Portfolio Notes

This service demonstrates:
- **API Gateway pattern** — single entry point, cross-cutting concerns in one place
- **OAuth2 Resource Server** — JWT validation without session state (stateless auth)
- **Reactive programming** — WebFlux/Project Reactor for non-blocking I/O
- **Resilience patterns** — circuit breaker, rate limiter (Resilience4j)
- **Service discovery integration** — dynamic routing via Eureka (`lb://` prefix)
- **Distributed tracing** — trace IDs injected into all forwarded requests
