# How to Run

Two independent projects: `saga-orchestration/` and `saga-choreography/`.
They use the **same ports**, so run **one at a time**.

## Prerequisites

| Tool | Version | Check |
|---|---|---|
| JDK | 21 or newer | `java -version` |
| Maven | 3.9+ | `mvn -v` |
| Docker Desktop | Compose v2.1+, **Engine running**, Linux containers | `docker info > /dev/null && echo "docker ok"` |
| Shell | Git Bash (Windows), bash/zsh (Linux, macOS) | |

## Quick start (recommended)

```bash
cd saga-orchestration          # or: cd saga-choreography
./scripts/start-local.sh       # Docker infra -> build -> start all services -> wait until UP
./scripts/demo.sh              # run the 3 scenarios
./scripts/stop-local.sh        # stop the services
```

`start-local.sh` steps:
0. Checks that the Docker engine is running.
1. `docker compose up -d --wait postgres kafka`, then starts Kafka UI.
2. `mvn clean install -DskipTests`.
3. Starts each service in the background with `-Duser.timezone=UTC`. Logs go to `logs/<service>.log`.
4. Polls `/actuator/health` on each port until it is `UP` (max 180 s).

## Stop options

| Command | Services | Docker containers | Data (Postgres / Kafka) |
|---|---|---|---|
| `./scripts/stop-local.sh` | stopped | running | kept |
| `./scripts/stop-local.sh --infra` | stopped | removed | kept |
| `./scripts/stop-local.sh --reset` | stopped | removed | **deleted** |

## Switching between the projects

```bash
./scripts/stop-local.sh --reset
cd ../saga-choreography        # or ../saga-orchestration
./scripts/start-local.sh
./scripts/demo.sh
```

## Manual run (one terminal per service)

```bash
cd saga-orchestration
docker compose up -d --wait postgres kafka
mvn clean install -DskipTests                 # installs the shared "common" module first

mvn -pl order-service spring-boot:run         # 8081
mvn -pl payment-service spring-boot:run       # 8082
mvn -pl shipping-service spring-boot:run      # 8083
mvn -pl saga-orchestrator spring-boot:run     # 8084 (orchestration only)
```

`spring-boot:run` blocks while the service is running, so each service needs its own terminal.

## Run everything in containers

```bash
docker compose --profile apps up -d --build
docker compose --profile apps down
```

## Ports and URLs

| Component | URL |
|---|---|
| order-service | http://localhost:8081/api/orders |
| payment-service | http://localhost:8082/api/wallets/C-1001 |
| shipping-service | http://localhost:8083/api/shipments/order/{orderId} |
| saga-orchestrator (orchestration only) | http://localhost:8084/api/sagas/order/{orderId} |
| Health (any service) | http://localhost:808x/actuator/health |
| Kafka UI | http://localhost:8080 |
| PostgreSQL | localhost:5432, user `saga` / password `saga` |
| Kafka (from host) | localhost:9092 (inside Docker: kafka:29092) |

## Demo scenarios

`demo.sh` resets the demo wallets at the start of every run (C-1001 = 100,000, C-1002 = 500).

| # | Request | Expected result |
|---|---|---|
| 1 | C-1001, 45,000, pincode 560001 | Order `COMPLETED`, payment `CHARGED`, shipment `ARRANGED` |
| 2 | C-1002, 45,000 | Order `CANCELLED`, payment `FAILED`, no shipment |
| 3 | C-1001, 1,000, pincode `000000` | Shipment `FAILED`, payment `REFUNDED`, order `CANCELLED` |

Final C-1001 balance: **55,000**. Unserviceable pincodes are `000000` and `999999`, set in `shipping-service/src/main/resources/application.yml`.

### Place an order by hand

```bash
curl -X POST localhost:8081/api/orders -H 'Content-Type: application/json' -d '{
  "customerId": "C-1001",
  "items": [{"sku": "SKU-LAPTOP", "quantity": 1, "unitPrice": 45000}],
  "shippingAddress": {"line1": "12 MG Road", "city": "Bengaluru", "pincode": "560001"}
}'
# 202 Accepted with status PENDING. Poll GET /api/orders/{id} for the final status.
```

## Useful inspection commands

```bash
# Service logs
tail -f logs/order-service.log

# Outbox rows (orchestration project; use order_db / payment_db / shipping_db for the others)
docker compose exec postgres psql -U saga -d orchestrator_db \
  -c "select message_type, topic, published_at from outbox_event order by created_at desc limit 10"

# Reset a wallet by hand
docker compose exec postgres psql -U saga -d payment_db \
  -c "update customer_wallet set balance = 100000 where customer_id = 'C-1001'"

# Tests (see TESTING.md)
mvn test                     # unit tests, no Docker
mvn verify                   # + integration tests (Testcontainers, needs Docker)
./scripts/perf-test.sh smoke # performance smoke test against the running stack
```

## Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| `failed to connect to the docker API at npipe:////./pipe/dockerDesktopLinuxEngine` | Docker Desktop engine not running | Open Docker Desktop and wait for "Engine running". If it won't start: run `wsl --update` as admin, enable virtualization in BIOS, and switch to Linux containers. |
| `Could not find artifact com.s2.saga:common:jar` | `common` not installed in `~/.m2` | Run `mvn clean install -DskipTests` from the project root first. |
| `Connection to localhost:5432 refused` | Postgres container not running | `docker compose up -d --wait postgres kafka` |
| `FATAL: invalid value for parameter "TimeZone": "Asia/Calcutta"` | The Windows JVM reports a legacy zone name that Postgres 17 rejects | Already fixed: each `main()` sets UTC. With older code, add `-Dspring-boot.run.jvmArguments="-Duser.timezone=UTC"`. |
| `port is already allocated` (5432 / 9092 / 8080) | Local Postgres, Kafka or another app is using the port | Stop it (e.g. in `services.msc`) or change the port mapping in `docker-compose.yml` and `application.yml`. |
| Scenario 1 says "Insufficient balance" | Wallet balance carried over from earlier runs | Use the current `demo.sh` (it resets wallets), or run `./scripts/stop-local.sh --reset`. |
| `demo.sh` says no service is responding | Services not started yet | `./scripts/start-local.sh` |
| A service did not reach `UP` | See its log | `tail -n 100 logs/<service>.log` |
| `rm -rf` reports "Device or resource busy" (Windows) | A Java process or editor still holds a file | `./scripts/stop-local.sh`, close editors, retry. |
