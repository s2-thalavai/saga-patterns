#!/usr/bin/env bash
# One-command local start (Git Bash on Windows, Linux, macOS):
#   infra (Docker) -> build -> start all services in background -> wait for health
# Logs: ./logs/<service>.log     Stop: ./scripts/stop-local.sh
set -euo pipefail
cd "$(dirname "$0")/.."

SERVICES=(order-service:8081 payment-service:8082 shipping-service:8083 saga-orchestrator:8084)
JVM_ARGS="-Duser.timezone=UTC"

echo "==> 0. Checking Docker"
if ! docker info > /dev/null 2>&1; then
  echo "Docker engine is not running. Start Docker Desktop, wait for 'Engine running', then retry." >&2
  exit 1
fi

echo "==> 1. Starting Postgres + Kafka (waits until healthy)"
docker compose up -d --wait postgres kafka
docker compose up -d kafka-ui

echo "==> 2. Building all modules"
mvn -q clean install -DskipTests

echo "==> 3. Starting services in background"
mkdir -p logs
for entry in "${SERVICES[@]}"; do
  name=${entry%%:*}
  nohup mvn -q -pl "$name" spring-boot:run -Dspring-boot.run.jvmArguments="$JVM_ARGS" > "logs/$name.log" 2>&1 &
  echo "    $name -> logs/$name.log"
done

echo "==> 4. Waiting for services to report UP (max 180s)"
for entry in "${SERVICES[@]}"; do
  name=${entry%%:*}; port=${entry##*:}
  for i in $(seq 1 90); do
    if curl -sf "http://localhost:$port/actuator/health" | grep -q '"UP"'; then
      echo "    $name UP on :$port"; break
    fi
    if [ "$i" -eq 90 ]; then
      echo "    $name did not start - last log lines:" >&2
      tail -n 30 "logs/$name.log" >&2
      exit 1
    fi
    sleep 2
  done
done

echo
echo "All services running. Kafka UI: http://localhost:8080"
echo "Run the scenarios:  ./scripts/demo.sh"
echo "Stop everything:    ./scripts/stop-local.sh"
