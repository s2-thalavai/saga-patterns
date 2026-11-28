package com.s2.saga.order.messaging;

import com.s2.saga.common.contract.PaymentEvent;
import com.s2.saga.common.contract.ShippingEvent;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.IdempotencyGuard;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.order.app.OrderService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Order Service has to know about BOTH downstream services' events to work out the order's
 * final status - this is the "complexity in understanding" from the diagram: the workflow
 * is spread across every participant.
 */
@Component
public class OrderSagaEventListener {

    private static final String GROUP = "order-service";

    private final JsonCodec codec;
    private final IdempotencyGuard idempotency;
    private final OrderService orderService;

    public OrderSagaEventListener(JsonCodec codec, IdempotencyGuard idempotency, OrderService orderService) {
        this.codec = codec;
        this.idempotency = idempotency;
        this.orderService = orderService;
    }

    @KafkaListener(topics = Topics.PAYMENT_EVENTS, groupId = GROUP)
    @Transactional
    public void onPaymentEvent(String payload) {
        PaymentEvent event = codec.read(payload, PaymentEvent.class);
        if (!idempotency.firstDelivery(event.messageId())) {
            return;
        }
        switch (event) {
            case PaymentEvent.PaymentProcessed e -> orderService.confirmPayment(e.orderId());
            case PaymentEvent.PaymentFailed e -> orderService.cancelOrder(e.orderId(), "Payment failed: " + e.reason());
            case PaymentEvent.PaymentRefunded e -> { /* order was already cancelled on ShippingFailed */ }
        }
    }

    /** Step 5: Shipping Arranged -> order is complete. */
    @KafkaListener(topics = Topics.SHIPPING_EVENTS, groupId = GROUP)
    @Transactional
    public void onShippingEvent(String payload) {
        ShippingEvent event = codec.read(payload, ShippingEvent.class);
        if (!idempotency.firstDelivery(event.messageId())) {
            return;
        }
        switch (event) {
            case ShippingEvent.ShippingArranged e -> orderService.completeOrder(e.orderId(), e.trackingNumber());
            case ShippingEvent.ShippingFailed e -> orderService.cancelOrder(e.orderId(),
                    "Shipping failed: " + e.reason() + " (payment is refunded by Payment Service)");
        }
    }
}
