// k6 load test for the Order -> Payment -> Shipping saga.
// Works for both saga-orchestration and saga-choreography (same Order API).
//
// Measures two things:
//   1. HTTP latency of POST /api/orders (the synchronous part)
//   2. End-to-end saga time: from POST until the order reaches COMPLETED / CANCELLED (the asynchronous part)
// and checks that every saga ends in the RIGHT state (happy / payment-fail / shipping-fail mix).
//
// Run: ./scripts/perf-test.sh [smoke|load|stress|spike]
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8081';
const PROFILE = __ENV.PROFILE || 'load';
const PERF_CUSTOMERS = 200;           // C-P0001..C-P0200, seeded with large balances by perf-test.sh
const SAGA_TIMEOUT_MS = 30000;
const POLL_INTERVAL_S = 0.25;

const sagaDuration = new Trend('saga_completion_ms', true);
const sagaDurationHappy = new Trend('saga_completion_happy_ms', true);
const sagaCorrect = new Rate('saga_outcome_correct');
const sagaTimeouts = new Counter('saga_timeouts');
const sagasCompleted = new Counter('sagas_completed');
const sagasCancelled = new Counter('sagas_cancelled');

const PROFILES = {
  // 1 virtual user for 30 s: sanity check before a real run
  smoke: { executor: 'constant-vus', vus: 1, duration: '30s' },
  // steady 20 orders/s for 2 min
  load: {
    executor: 'ramping-arrival-rate', startRate: 5, timeUnit: '1s', preAllocatedVUs: 100, maxVUs: 400,
    stages: [{ target: 20, duration: '30s' }, { target: 20, duration: '2m' }, { target: 0, duration: '15s' }],
  },
  // keep increasing until something breaks
  stress: {
    executor: 'ramping-arrival-rate', startRate: 10, timeUnit: '1s', preAllocatedVUs: 200, maxVUs: 1000,
    stages: [{ target: 50, duration: '1m' }, { target: 100, duration: '1m' }, { target: 150, duration: '1m' }, { target: 0, duration: '30s' }],
  },
  // sudden burst, then back to normal: does the backlog drain?
  spike: {
    executor: 'ramping-arrival-rate', startRate: 5, timeUnit: '1s', preAllocatedVUs: 200, maxVUs: 1000,
    stages: [{ target: 5, duration: '30s' }, { target: 150, duration: '10s' }, { target: 150, duration: '30s' }, { target: 5, duration: '10s' }, { target: 5, duration: '1m' }],
  },
};

export const options = {
  scenarios: { saga: PROFILES[PROFILE] },
  thresholds: {
    'http_req_failed{name:place_order}': ['rate<0.01'],
    'http_req_duration{name:place_order}': ['p(95)<300'],
    'http_req_duration{name:get_order}': ['p(95)<200'],
    saga_outcome_correct: ['rate>0.99'],
    saga_completion_happy_ms: ['p(95)<10000'],
    saga_timeouts: ['count<1'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

// 80% happy path, 10% payment failure, 10% shipping failure
function pickScenario() {
  const r = Math.random();
  const perfCustomer = 'C-P' + String(1 + Math.floor(Math.random() * PERF_CUSTOMERS)).padStart(4, '0');
  if (r < 0.8) return { kind: 'happy', customerId: perfCustomer, amount: 10 + Math.floor(Math.random() * 490), pincode: '560001', expect: 'COMPLETED' };
  if (r < 0.9) return { kind: 'payment_fail', customerId: 'C-1002', amount: 1000, pincode: '560001', expect: 'CANCELLED' };
  return { kind: 'shipping_fail', customerId: perfCustomer, amount: 25, pincode: '000000', expect: 'CANCELLED' };
}

export function setup() {
  const res = http.get(`${BASE_URL}/actuator/health`);
  if (res.status !== 200) {
    throw new Error(`order-service not reachable at ${BASE_URL} (status ${res.status}). Start the services first.`);
  }
}

export default function () {
  const s = pickScenario();
  const body = JSON.stringify({
    customerId: s.customerId,
    items: [{ sku: 'SKU-PERF', quantity: 1, unitPrice: s.amount }],
    shippingAddress: { line1: '12 MG Road', city: 'Bengaluru', pincode: s.pincode },
  });

  const started = Date.now();
  const res = http.post(`${BASE_URL}/api/orders`, body, {
    headers: { 'Content-Type': 'application/json' },
    tags: { name: 'place_order', scenario_kind: s.kind },
  });
  if (!check(res, { 'order accepted (202)': (r) => r.status === 202 })) {
    sagaCorrect.add(false, { scenario_kind: s.kind });
    return;
  }
  const orderId = res.json('id');

  // Poll until the saga reaches a terminal state
  while (Date.now() - started < SAGA_TIMEOUT_MS) {
    sleep(POLL_INTERVAL_S);
    const get = http.get(`${BASE_URL}/api/orders/${orderId}`, { tags: { name: 'get_order' } });
    if (get.status !== 200) continue;
    const status = get.json('status');
    if (status === 'COMPLETED' || status === 'CANCELLED') {
      const elapsed = Date.now() - started;
      sagaDuration.add(elapsed, { scenario_kind: s.kind });
      if (s.kind === 'happy') sagaDurationHappy.add(elapsed);
      (status === 'COMPLETED' ? sagasCompleted : sagasCancelled).add(1);
      const correct = status === s.expect;
      sagaCorrect.add(correct, { scenario_kind: s.kind });
      check(get, { [`${s.kind} ends ${s.expect}`]: () => correct });
      return;
    }
  }
  sagaTimeouts.add(1, { scenario_kind: s.kind });
  sagaCorrect.add(false, { scenario_kind: s.kind });
}
