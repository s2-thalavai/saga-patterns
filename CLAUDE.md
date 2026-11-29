# CLAUDE.md

Guidance for Claude (and other AI coding agents) working in this repository.

## What this repo is

Two independent Maven multi-module projects that implement the same *Order → Payment → Shipping* saga:

- `saga-orchestration/`: a central `saga-orchestrator` service drives the flow with commands and replies.
- `saga-choreography/`: no coordinator; services react to each other's domain events.

The projects share no code. Each has its own `common` module. When you change shared infrastructure
(outbox, idempotency, Kafka config), apply the same change to **both** `common` modules unless the user says otherwise.

## Tech stack (versions matter)

- Java 21: records, sealed interfaces, pattern-matching `switch`. Code also runs on newer JDKs.
- Spring Boot **4.1.0** (Spring Framework 7, Spring Kafka 4, Hibernate 7, Jakarta Persistence 3.2)
- **Jackson 3**: package `tools.jackson.*` for databind. The annotations are still `com.fasterxml.jackson.annotation.*`.
- PostgreSQL 17, Flyway 12, Apache Kafka 4.1 (KRaft)
- Boot 4 uses modular starters. Use `spring-boot-starter-webmvc`, `spring-boot-starter-kafka` and
  `spring-boot-starter-flyway` (with `flyway-database-postgresql`). Plain `spring-kafka` / `flyway-core` do **not** auto-configure.

## Commands

Run these from inside `saga-orchestration/` or `saga-choreography/`:

```bash
mvn clean install -DskipTests        # build all modules (common must be installed before services run)
mvn test                             # unit tests
./scripts/start-local.sh             # docker infra + build + start all services + wait for health
./scripts/demo.sh                    # 3 end-to-end scenarios (resets demo wallets first)
./scripts/stop-local.sh [--infra|--reset]
mvn -pl <module> spring-boot:run     # run one service
```

See `HOW_TO_RUN.md` for full instructions and troubleshooting.

## Layout (per project)

```
common/                 contracts + messaging infrastructure (plain jar, no main class)
  contract/             Topics, SagaMessage, ShippingAddress, sealed message interfaces
  messaging/            OutboxEvent/Publisher/Relay, IdempotencyGuard, ProcessedMessage, JsonCodec
  config/               KafkaConfig (topics + DefaultErrorHandler/DLT), SchedulingConfig
  resources/db/migration/V1__messaging_infrastructure.sql
<service>/
  com/s2/saga/<Name>Application.java      main class in ROOT package com.s2.saga
  com/s2/saga/<svc>/domain|app|api|messaging
  resources/db/migration/V2__*.sql
```

Ports: order 8081, payment 8082, shipping 8083, orchestrator 8084. Each service has its own database.

## Architecture rules: do not break these

1. **Main classes live in package `com.s2.saga`** so component, entity and repository scanning picks up
   `com.s2.saga.common.*` without `@EntityScan` / `@EnableJpaRepositories`. Don't move them into sub-packages.
2. **Never send to Kafka directly from business code.** Call `OutboxPublisher.publish(topic, message)` inside
   the same `@Transactional` as the state change. It uses `Propagation.MANDATORY` and fails outside a transaction.
   Only `OutboxRelay` touches `KafkaTemplate`.
3. **Every listener follows this shape:**
   ```java
   @KafkaListener(topics = Topics.X, groupId = "<service-name>")
   @Transactional
   public void on(String payload) {
       var msg = codec.read(payload, SealedType.class);
       if (!idempotency.firstDelivery(msg.messageId())) return;
       switch (msg) { case ... -> ... }   // exhaustive over the sealed interface
   }
   ```
4. **Kafka key is always `orderId`** (set by `OutboxEvent`). That keeps each saga's messages in order on one partition.
5. **Domain services must not know about Kafka or the saga pattern.** For example, `PaymentService` returns
   `ChargeOutcome` and the listener maps it to the project's message contract. Keep that separation.
6. **State transitions live on the entity** (`SagaInstance`, `Order`, `Payment`) and guard against invalid moves.
7. **Schema is owned by Flyway.** `ddl-auto: validate`; never switch to `update`/`create`. `V1` is reserved for
   the shared messaging tables in `common`, so service migrations start at `V2`. Never edit an applied migration;
   add `V3__...`.
8. **Business-level idempotency**: a single payment and a single shipment per `orderId`, even if two messages carry different message ids.
9. All `main()` methods set `TimeZone.setDefault(UTC)`. Keep this: the Postgres 17 image rejects legacy zone
   names (e.g. `Asia/Calcutta`) that some Windows JVMs report.

## Adding a new message type (checklist)

1. Add a nested `record` to the right sealed interface in `common/contract`, with a static `of(...)` factory that
   generates `messageId`.
2. Register it in that interface's `@JsonSubTypes`.
3. The compiler will flag every non-exhaustive `switch`. Handle the new case in each listener.
4. If it needs a new topic, add it to `Topics` and `Topics.ALL` (topics are auto-created by `KafkaConfig`).
5. Orchestration only: add the transition method to `SagaInstance` and extend `SagaState` and `SagaInstanceTest`.

## Adding a new saga participant service

Copy the structure of `shipping-service`: pom (depends on `common`), `Application` in `com.s2.saga`,
`application.yml` (own port, own `*_db`, own consumer `group-id`), `V2__*.sql`, a database line in
`docker/postgres/init.sql`, and a service entry in `docker-compose.yml` plus the `SERVICES` list in
`scripts/start-local.sh` and `PORTS` in `scripts/stop-local.sh`.

## Testing

See `TESTING.md`. Summary:
- `mvn test`: unit tests (`*Test.java`, surefire). No Docker. Mock with Mockito; use `TestJson.codec()` for a real Jackson 3 codec.
- `mvn verify`: plus integration tests (`*IT.java`, failsafe). Extend `com.s2.saga.common.test.AbstractIntegrationTest`
  (from the `common` test-jar) and add `@SpringBootTest(webEnvironment = NONE)` on the IT class. Use `KafkaTestClient`
  to send raw messages and `awaitMessage(topic, orderId, type, TIMEOUT)` to assert on outputs. Always use a fresh
  random `orderId` per test, because containers and topics are shared across tests.
- `./scripts/perf-test.sh [smoke|load|stress|spike]`: k6 against the running stack (`perf/saga-load-test.js`).
- Tests run with `-Duser.timezone=UTC` (surefire/failsafe argLine) for the same reason as the `main()` methods.
- When adding a message type: extend `JsonCodecTest`, the listener unit test, and the service IT.

## Code style

- Constructor injection only; no field `@Autowired`; no Lombok.
- Entities: `protected` no-arg constructor, static factory methods, getters only, assigned `UUID` ids, `@Version`.
- Use `Instant` for timestamps (`timestamptz`), `BigDecimal` with `numeric(12,2)` for money, and enums stored as `STRING`.
- Log saga transitions at INFO with the orderId.

## Known limitations / backlog

- No saga timeouts (sagas stuck in `PAYMENT_PENDING` / `SHIPPING_PENDING` are not failed automatically).
- With several instances of one service, the outbox relay can reorder messages for the same order.
- No cross-service end-to-end JUnit test; `demo.sh` and the k6 test cover the full flow.
- Contracts are shared Java records; Avro/Protobuf + Schema Registry would decouple them.
- No tracing yet (OpenTelemetry).
