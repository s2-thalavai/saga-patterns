# Choreography-based Saga

![Choreography-based saga](../docs/images/diagram-choreography.png)

```
User ─► Order Service ─(1) OrderCreated─► order.events ─► Payment Service
                                                              │
        ┌──────────── (2) PaymentProcessed / PaymentFailed ◄──┘  payment.events
        ▼                                         │
 Shipping Service (3) ◄───────────────────────────┤ (Order Service also listens)
        │
        └─(4) ShippingArranged / ShippingFailed ─► shipping.events
                         │                              │
                         ▼ (5)                          ▼ compensation
                   Order Service              Payment Service refunds → PaymentRefunded
```

There is no central coordinator. The workflow lives in each service's listeners:
- `order-service/.../OrderSagaEventListener` – derives the order status from payment + shipping events
- `payment-service/.../PaymentSagaEventListener` – charges on `OrderCreated`, **refunds on `ShippingFailed`**
- `shipping-service/.../ShippingSagaEventListener` – ships on `PaymentProcessed`

Trade-offs from the diagram, as they show up in this code:
- **Coupling**: `PaymentProcessed` carries the shipping address only because Shipping needs it.
- **Complexity**: `payment.events` and `shipping.events` are different topics, so the Order Service may
  see `ShippingArranged` before `PaymentProcessed`. `Order.confirmPayment()` handles this (see `OrderTest`).
- **Cyclic dependencies**: Payment → Shipping (via `PaymentProcessed`) and Shipping → Payment (via `ShippingFailed`).

| Module | Port | DB |
|---|---|---|
| order-service | 8081 | order_db |
| payment-service | 8082 | payment_db |
| shipping-service | 8083 | shipping_db |

See the root README for how to run it.
