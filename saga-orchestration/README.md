# Orchestration-based Saga

![Orchestration-based saga](../docs/images/diagram-orchestration.png)

![SagaInstance state machine](../docs/images/diagram-saga-state-machine.png)

```
            (1) create order + (2) OrderCreated ──► order.events
Order Service ◄── (7) CompleteOrder / CancelOrder ── order.commands ◄──┐
                                                                       │
                     ┌──────────── saga-orchestrator ──────────────────┤
                     │  persisted SagaInstance state machine           │
(3) ProcessPayment / RefundPayment ─► payment.commands ─► Payment Service
(4) PaymentCompleted / Failed / Refunded ◄─ payment.replies ◄──┘
(5) InitiateShipping ─► shipping.commands ─► Shipping Service
(6) OrderShipped / ShippingFailed ◄─ shipping.replies ◄──┘
```

State machine (`SagaInstance`):
```
PAYMENT_PENDING ─PaymentCompleted─► SHIPPING_PENDING ─OrderShipped─► COMPLETED
      │                                   │
 PaymentFailed                      ShippingFailed
      ▼                                   ▼
    FAILED                         COMPENSATING ─PaymentRefunded─► COMPENSATED
```

Key class: `saga-orchestrator/.../OrderCreationSagaOrchestrator.java`.
Inspect a saga: `GET http://localhost:8084/api/sagas/order/{orderId}`.

| Module | Port | DB |
|---|---|---|
| order-service | 8081 | order_db |
| payment-service | 8082 | payment_db |
| shipping-service | 8083 | shipping_db |
| saga-orchestrator | 8084 | orchestrator_db |

![demo.sh output](../docs/images/orchestration-demo.png)

See the root README for how to run it.
