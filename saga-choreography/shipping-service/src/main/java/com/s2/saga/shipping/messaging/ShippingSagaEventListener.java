package com.s2.saga.shipping.messaging;

import com.s2.saga.common.contract.PaymentEvent;
import com.s2.saga.common.contract.ShippingEvent;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.IdempotencyGuard;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.messaging.OutboxPublisher;
import com.s2.saga.shipping.app.ShipmentOutcome;
import com.s2.saga.shipping.app.ShippingService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Step 3 -> 4: Payment Processed -> arrange shipment -> Shipping Arranged / Shipping Failed. */
@Component
public class ShippingSagaEventListener {

    private final JsonCodec codec;
    private final IdempotencyGuard idempotency;
    private final ShippingService shippingService;
    private final OutboxPublisher outbox;

    public ShippingSagaEventListener(JsonCodec codec, IdempotencyGuard idempotency,
                                     ShippingService shippingService, OutboxPublisher outbox) {
        this.codec = codec;
        this.idempotency = idempotency;
        this.shippingService = shippingService;
        this.outbox = outbox;
    }

    @KafkaListener(topics = Topics.PAYMENT_EVENTS, groupId = "shipping-service")
    @Transactional
    public void onPaymentEvent(String payload) {
        PaymentEvent event = codec.read(payload, PaymentEvent.class);
        if (!idempotency.firstDelivery(event.messageId())) {
            return;
        }
        switch (event) {
            case PaymentEvent.PaymentProcessed e -> {
                ShippingEvent result = switch (
                        shippingService.arrange(e.orderId(), e.customerId(), e.shippingAddress().pincode())) {
                    case ShipmentOutcome.Arranged a -> ShippingEvent.ShippingArranged.of(e.orderId(), a.trackingNumber());
                    case ShipmentOutcome.Rejected r -> ShippingEvent.ShippingFailed.of(e.orderId(), r.reason());
                };
                outbox.publish(Topics.SHIPPING_EVENTS, result);
            }
            case PaymentEvent.PaymentFailed e -> { /* not our concern */ }
            case PaymentEvent.PaymentRefunded e -> { /* not our concern */ }
        }
    }
}
