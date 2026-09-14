# Backend — stock reservation service

Java 21 · Spring Boot 3 · Spring Kafka · PostgreSQL · Flyway

## Run

```bash
# Requires PostgreSQL on :5432 and Kafka on :9092
# (docker compose -f ../infra/docker-compose.yml up -d postgres kafka)
./gradlew bootRun
```

The service listens on `:8080`. Actuator health is at
`/actuator/health`, Prometheus metrics at `/actuator/prometheus`.

## Test

```bash
./gradlew test              # unit + integration (integration needs Docker for Testcontainers)
./gradlew test --tests '*Test'   # unit only
```

## Package structure

| Package          | Responsibility                                                   |
|------------------|-----------------------------------------------------------------|
| `domain`         | Entities, the stock invariant, domain exceptions — no framework |
| `reservation`    | Synchronous reservation use case + REST API                     |
| `stockmovement`  | Asynchronous Kafka consumer, retry topics, dead-letter handling |
| `inbox`          | Consumer-side idempotency (event de-duplication)                |
| `outbox`         | Transactional outbox and the relay that publishes domain events |
| `support`        | Persistence-exception classification, global error handling     |
| `config`         | Typed configuration, Kafka topic and observability setup        |

## Configuration

All tunables live under `inventory.*` in `application.yml` and bind to
`config.InventoryProperties`. The `docker` profile overrides host names for the
Compose network.

### Auth (phase 1)

Operator route protection is available behind a flag:

- `inventory.security.enabled=false` (default): auth layer disabled.
- `inventory.security.enabled=true`: JWT auth enabled for stock admin,
  dead-letter operations, reservation confirm, and reservation release.
- `inventory.security.roles-claim=roles`: claim used to map app roles.

When enabled, configure one of:

- `spring.security.oauth2.resourceserver.jwt.issuer-uri`, or
- `spring.security.oauth2.resourceserver.jwt.jwk-set-uri`.

Route roles:

- `ROLE_OPS_ADMIN`: stock write + dead-letter access
- `ROLE_ORDER_MANAGER` or `ROLE_OPS_ADMIN`: reservation confirm/release
