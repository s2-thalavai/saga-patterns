#!/usr/bin/env bash
# Performance test with k6 against the running services.
#   ./scripts/perf-test.sh            -> load profile (20 orders/s, ~3 min)
#   ./scripts/perf-test.sh smoke      -> 1 user, 30 s
#   ./scripts/perf-test.sh stress     -> ramp to 150 orders/s
#   ./scripts/perf-test.sh spike      -> burst to 150 orders/s, then back down
# Uses a local k6 if installed, otherwise the grafana/k6 Docker image.
set -euo pipefail
cd "$(dirname "$0")/.."
PROFILE="${1:-load}"

if ! curl -sf http://localhost:8081/actuator/health > /dev/null; then
  echo "order-service is not running on :8081. Start everything first: ./scripts/start-local.sh" >&2
  exit 1
fi

echo "==> Seeding perf wallets"
docker compose exec -T postgres psql -q -U saga -d payment_db < perf/seed-perf-data.sql

mkdir -p perf/results
SUMMARY="perf/results/summary-$PROFILE-$(date +%Y%m%d-%H%M%S).txt"

echo "==> Running k6 profile '$PROFILE'"
if command -v k6 > /dev/null 2>&1; then
  k6 run -e PROFILE="$PROFILE" -e BASE_URL=http://localhost:8081 perf/saga-load-test.js | tee "$SUMMARY"
else
  # MSYS_NO_PATHCONV stops Git Bash on Windows from rewriting arguments that look like paths
  MSYS_NO_PATHCONV=1 docker run --rm -i \
    --add-host=host.docker.internal:host-gateway \
    -e PROFILE="$PROFILE" -e BASE_URL=http://host.docker.internal:8081 \
    grafana/k6 run - < perf/saga-load-test.js | tee "$SUMMARY"
fi
echo
echo "Summary saved to $SUMMARY"
