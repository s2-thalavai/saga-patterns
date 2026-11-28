#!/usr/bin/env bash
# Runs the three saga scenarios end-to-end. Requires all services running.
set -euo pipefail

for port in 8081 8082 8083; do
  if ! curl -sf "http://localhost:$port/actuator/health" > /dev/null; then
    echo "No service is responding on :$port. Start the services first: ./scripts/start-local.sh" >&2
    exit 1
  fi
done

# Reset the demo wallets so every run starts from the same balances
docker compose exec -T postgres psql -q -U saga -d payment_db -c \
  "update customer_wallet set balance = case customer_id when 'C-1001' then 100000 when 'C-1002' then 500 end
   where customer_id in ('C-1001', 'C-1002')" > /dev/null
echo "(demo wallets reset: C-1001 = 100000, C-1002 = 500)"
echo

place() { # $1 customer, $2 unitPrice, $3 pincode
  curl -s -X POST localhost:8081/api/orders -H 'Content-Type: application/json' -d "{
    \"customerId\": \"$1\",
    \"items\": [{\"sku\": \"SKU-LAPTOP\", \"quantity\": 1, \"unitPrice\": $2}],
    \"shippingAddress\": {\"line1\": \"12 MG Road\", \"city\": \"Bengaluru\", \"pincode\": \"$3\"}
  }" | sed -E 's/.*"id":"([^"]+)".*/\1/'
}

show() { # $1 orderId
  local id=$1
  sleep 4
  echo "-- order:";   curl -s localhost:8081/api/orders/$id; echo
  echo "-- payment:"; curl -s localhost:8082/api/payments/order/$id; echo
  echo "-- shipment:"; curl -s localhost:8083/api/shipments/order/$id; echo
  echo "-- saga:";   curl -s localhost:8084/api/sagas/order/$id; echo
}

echo "### 1. Happy path (C-1001 has funds, pincode serviceable) -> COMPLETED"
show "$(place C-1001 45000 560001)"

echo; echo "### 2. Payment fails (C-1002 has only 500) -> CANCELLED, nothing to compensate"
show "$(place C-1002 45000 560001)"

echo; echo "### 3. Shipping fails (pincode 000000) -> payment REFUNDED, order CANCELLED"
show "$(place C-1001 1000 000000)"

echo; echo "-- wallet C-1001 (should be 100000 - 45000 = 55000 after refund of scenario 3):"
curl -s localhost:8082/api/wallets/C-1001; echo
