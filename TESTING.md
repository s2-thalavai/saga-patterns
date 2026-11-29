# Testing

Both projects have three layers of tests:

| Layer | What it proves | Tooling | Needs | Command |
|---|---|---|---|---|
| **Unit** (`*Test.java`) | Domain rules, service logic, listener routing, message contracts | JUnit 5, AssertJ, Mockito | Nothing (no Docker) | `mvn test` |
| **Integration** (`*IT.java`) | Each real service against real PostgreSQL + Kafka: Flyway schema, JPA mappings, outbox relay, Kafka listeners, idempotency, compensation | Testcontainers, Awaitility | Docker running | `mvn verify` |
| **Performance** | Throughput, HTTP latency, end-to-end saga time and correctness under load | k6 | Running stack (`start-local.sh`) | `./scripts/perf-test.sh` |

Run every command from inside `saga-orchestration/` or `saga-choreography/`.

## Unit tests

```bash
mvn test                              # all modules
mvn -pl payment-service -am test      # one service (+ the common module it needs)
```

| Module | Tests |
|---|---|
| `common` | `JsonCodecTest`: every message type round-trips as the right sealed subtype; garbage is non-retryable · `OutboxPublisherTest`: key = orderId, type in payload · `OutboxRelayTest`: marks published on success, leaves the row for retry on failure · `IdempotencyGuardTest` |
| `order-service` | `OrderTest`: totals, idempotent complete/cancel, terminal states, reason truncation (choreography: out-of-order events) · `OrderServiceTest` · listener test |
| `payment-service` | `CustomerWalletTest` · `PaymentTest` · `PaymentServiceTest`: charge, decline, unknown customer, one payment per order, refund, idempotent refund · listener test |
| `shipping-service` | `ShippingServiceTest`: arrange, unserviceable pincode, one shipment per order · listener test |
| `saga-orchestrator` (orchestration only) | `SagaInstanceTest`: state machine · `OrderCreationSagaOrchestratorTest`: for each reply, the next state and the next command, plus duplicate and out-of-order handling |

Listener tests use the real `JsonCodec` (Jackson 3) with mocked services, so they also check that the JSON on the wire is routed to the right `case`.

## Integration tests (Testcontainers)

```bash
# Docker Desktop must show "Engine running"
mvn verify                            # unit + integration tests, all modules
mvn verify -DskipITs                  # unit tests only, through the verify phase
mvn -pl saga-orchestrator -am verify  # one module
```

- `common` ships `AbstractIntegrationTest` in its test-jar. It starts **one** `postgres:17` and **one** `apache/kafka:4.1.0` container per test JVM and points Spring at them with `@DynamicPropertySource`. The first run downloads both images.
- Each IT boots the **real** service (`@SpringBootTest`), so Flyway migrations, `ddl-auto: validate`, listeners and the outbox relay all run for real. The outbox poll interval is lowered to 100 ms in tests.
- `KafkaTestClient` plays the other services: it sends raw JSON to a topic, and waits for a message of a given `type` for a given `orderId`.

| Project | IT | Scenarios |
|---|---|---|
| orchestration | `OrderServiceIT` | Order persisted, `OrderCreated` relayed through the outbox; `CompleteOrder` / `CancelOrder` commands applied |
| orchestration | `PaymentServiceIT` | Charge → `PaymentCompleted`; insufficient balance → `PaymentFailed`; refund restores balance; **same message delivered twice → charged once**; **poison message → dead-letter topic, listener keeps working** |
| orchestration | `ShippingServiceIT` | Ship → `OrderShipped`; pincode 000000 → `ShippingFailed`; redelivery → one shipment |
| orchestration | `SagaOrchestratorIT` | Full happy path; payment failure (no shipping command sent); **shipping failure → `RefundPayment` → `PaymentRefunded` → `CancelOrder`, state `COMPENSATED`**; duplicate `OrderCreated` → one saga |
| choreography | `OrderServiceIT` | Payment then shipping → `COMPLETED`; **shipping event overtakes payment event → still `COMPLETED`**; payment failed / shipping failed → `CANCELLED` |
| choreography | `PaymentServiceIT` | `OrderCreated` → `PaymentProcessed` carrying the address; insufficient balance; **`ShippingFailed` → refund**; `ShippingArranged` → no refund; redelivery → charged once |
| choreography | `ShippingServiceIT` | `PaymentProcessed` → `ShippingArranged` / `ShippingFailed`; `PaymentFailed` ignored |

The full end-to-end flow across all services is covered by `./scripts/demo.sh` and by the performance test, which checks the final state of every saga.

## Performance tests (k6)

```bash
./scripts/start-local.sh              # stack must be running
./scripts/perf-test.sh smoke          # 1 user, 30 s: sanity check
./scripts/perf-test.sh                # load: ramp to 20 orders/s, hold 2 min
./scripts/perf-test.sh stress         # ramp 50 -> 100 -> 150 orders/s
./scripts/perf-test.sh spike          # 5 -> 150 -> 5 orders/s: does the backlog drain?
```

- Uses a local `k6` if installed, otherwise the `grafana/k6` Docker image (no install needed).
- Before each run, `perf/seed-perf-data.sql` creates 200 perf customers (`C-P0001`..`C-P0200`) with large balances, so load is spread over many wallet rows.
- Traffic mix: **80%** happy path, **10%** payment failure (C-1002), **10%** shipping failure (pincode 000000).
- Each virtual user places an order, then polls `GET /api/orders/{id}` every 250 ms until it is `COMPLETED` or `CANCELLED`, and checks that the outcome matches the scenario.
- The summary is printed and saved to `perf/results/summary-<profile>-<timestamp>.txt`.

### Metrics and pass/fail thresholds

| Metric | Meaning | Threshold |
|---|---|---|
| `http_req_duration{name:place_order}` | POST /api/orders latency | p95 < 300 ms |
| `http_req_failed{name:place_order}` | Rejected orders | < 1% |
| `http_req_duration{name:get_order}` | GET /api/orders/{id} latency | p95 < 200 ms |
| `saga_completion_happy_ms` | POST → `COMPLETED`, happy path | p95 < 10 s |
| `saga_completion_ms` | POST → terminal state, all scenarios (tagged by `scenario_kind`) | reported |
| `saga_outcome_correct` | Saga ended in the expected state | > 99% |
| `saga_timeouts` | Sagas not finished within 30 s | 0 |

k6 exits non-zero if a threshold fails, so the script can gate a CI pipeline.

### What usually limits throughput, and how to tune it

| Knob | Where | Effect |
|---|---|---|
| `saga.outbox.poll-interval-ms` (default 500) | each `application.yml` | Each saga crosses the outbox about 4 times (orchestration) or 3 times (choreography), so a lower interval cuts saga latency. Costs more DB polling. |
| `saga.outbox.batch-size` (default 100) | each `application.yml` | Messages relayed per poll; caps relay throughput at roughly batch-size × polls per second. |
| `spring.kafka.listener.concurrency` (default 1) | each `application.yml` | Consumer threads per listener. Up to 3 helps here, because topics have 3 partitions. |
| Topic partitions (3) | `KafkaConfig` | Upper bound on consumer parallelism per service. |
| Hikari pool size (default 10) | `spring.datasource.hikari.maximum-pool-size` | Raise with listener concurrency and HTTP load. |

While a test runs, watch the backlog building up:
```bash
docker compose exec postgres psql -U saga -d order_db -c "select count(*) from outbox_event where published_at is null"
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --describe --all-groups
```
Kafka UI (http://localhost:8080) shows consumer lag per group.

Use `./scripts/stop-local.sh --reset` between large runs to start from empty tables.

## CI suggestion

```bash
mvn -B verify                                         # unit + integration (runner needs Docker)
./scripts/start-local.sh && ./scripts/perf-test.sh smoke   # optional smoke perf gate
```
