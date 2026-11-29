# Saga Pattern – Orchestration vs Choreography

Two **independent** Maven multi-module projects implementing the same *Order → Payment → Shipping* saga
two different ways.

- **[HOW_TO_RUN.md](HOW_TO_RUN.md)**: setup, run, stop, ports, troubleshooting
- **[TESTING.md](TESTING.md)**: unit, integration (Testcontainers) and performance (k6) tests
- **[CLAUDE.md](CLAUDE.md)**: architecture rules and conventions for contributors and AI coding agents

| | `saga-orchestration/` | `saga-choreography/` |
|---|---|---|
| Who decides the next step | Central **saga-orchestrator** service (persisted state machine) | Nobody – each service reacts to events |
| Messages | Commands + replies (`payment.commands` / `payment.replies` …) | Domain events only (`order.events`, `payment.events`, `shipping.events`) |
| Services | order, payment, shipping, **saga-orchestrator** | order, payment, shipping |
| Compensation (shipping fails) | Orchestrator sends `RefundPayment` | Payment Service listens to `ShippingFailed` and refunds itself |
| "Where is my order?" | `GET /api/sagas/order/{id}` – one place | Reconstruct from each service |
| Diagram trade-off shown in code | Workflow logic centralised (`OrderCreationSagaOrchestrator`) | `PaymentProcessed` must forward the shipping address (coupling); Order Service must handle out-of-order events |

## Architecture

![Orchestration-based saga](docs/images/diagram-orchestration.png)

![Choreography-based saga](docs/images/diagram-choreography.png)

## Tech stack
Java 21 (records, sealed interfaces, pattern-matching `switch`) · Spring Boot 4.1 · Spring Data JPA / Hibernate 7 ·
PostgreSQL 17 (database-per-service) · Flyway · Apache Kafka 4.1 (KRaft, no ZooKeeper) · Spring Kafka 4 · Jackson 3 ·
Docker Compose · Kafka UI.

## Reliability patterns used in both projects (in each `common` module)
- **Transactional outbox** (`OutboxPublisher` + `OutboxRelay`): the state change and the outgoing message are committed
  in one local DB transaction, then relayed to Kafka. There is no dual-write problem. Uses `FOR UPDATE SKIP LOCKED`, so you can scale out.
- **Idempotent consumer** (`IdempotencyGuard` + `processed_message` table): at-least-once delivery is safe.
- **Business-level idempotency**: one payment / one shipment per `orderId`.
- **Kafka key = orderId**: all messages of one saga go to the same partition, in order.
- **Retries + dead-letter topic** (`DefaultErrorHandler` + `DeadLetterPublishingRecoverer`). Poison messages skip retries.
- **Optimistic locking** (`@Version`) on every aggregate.

![Transactional outbox and idempotent consumer](docs/images/diagram-outbox-flow.png)

## Run (either project, one at a time – they use the same ports)
Prerequisites: JDK 21+, Maven 3.9+, Docker Desktop with **Engine running**.

**One command** (Git Bash on Windows, Linux, macOS):
```bash
cd saga-orchestration            # or saga-choreography
./scripts/start-local.sh         # Docker infra -> build -> start all services -> wait until UP
./scripts/demo.sh                # run the 3 scenarios
./scripts/stop-local.sh          # stop services  (--infra: also Docker, keeps data | --reset: also Docker + delete data)
```
Service logs go to `logs/<service>.log`. Kafka UI: http://localhost:8080

**Manual alternative** (each service in its own terminal):
```bash
docker compose up -d --wait postgres kafka
mvn clean install -DskipTests
mvn -pl order-service spring-boot:run      # 8081
mvn -pl payment-service spring-boot:run    # 8082
mvn -pl shipping-service spring-boot:run   # 8083
mvn -pl saga-orchestrator spring-boot:run  # 8084 (orchestration only)
```
Or run everything in containers: `docker compose --profile apps up -d --build`.

> All services force the JVM time zone to UTC (in `main()`), because the Postgres 17 image rejects
> legacy zone names such as `Asia/Calcutta` that some Windows JVMs report.

## Demo output (orchestration, real run)

![start-local.sh output](docs/images/orchestration-start-local.png)

![demo.sh output: all three scenarios](docs/images/orchestration-demo.png)

## Demo data / scenarios
| Scenario | Request | Outcome |
|---|---|---|
| Happy path | customer `C-1001` (balance 100,000), pincode `560001` | order `COMPLETED` with tracking number |
| Payment fails | customer `C-1002` (balance 500), amount > 500 | order `CANCELLED`, nothing to compensate |
| Shipping fails | pincode `000000` or `999999` | payment `REFUNDED` (compensation), order `CANCELLED` |

```bash
curl -X POST localhost:8081/api/orders -H 'Content-Type: application/json' -d '{
  "customerId": "C-1001",
  "items": [{"sku": "SKU-LAPTOP", "quantity": 1, "unitPrice": 45000}],
  "shippingAddress": {"line1": "12 MG Road", "city": "Bengaluru", "pincode": "560001"}
}'
# 202 Accepted, status PENDING -> poll GET /api/orders/{id}
```

## Possible next steps
- Saga timeouts: a scheduled job that fails sagas stuck in `PAYMENT_PENDING` / `SHIPPING_PENDING`.
- Debezium CDC instead of polling the outbox.
- OpenTelemetry tracing across services (`spring-boot-starter-opentelemetry`).
- Avro/Protobuf + Schema Registry for contracts instead of shared Java records.
