package com.s2.saga.payment.messaging;

import com.s2.saga.common.contract.OrderEvent;
import com.s2.saga.common.contract.PaymentEvent;
import com.s2.saga.common.contract.ShippingEvent;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.IdempotencyGuard;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.messaging.OutboxPublisher;
import com.s2.saga.payment.app.ChargeOutcome;
import com.s2.saga.payment.app.PaymentService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PaymentSagaEventListener {

    private static final String GROUP = "payment-service";

    private final JsonCodec codec;
    private final IdempotencyGuard idempotency;
    private final PaymentService paymentService;
    private final OutboxPublisher outbox;

    public PaymentSagaEventListener(JsonCodec codec, IdempotencyGuard idempotency,
                                    PaymentService paymentService, OutboxPublisher outbox) {
        this.codec = codec;
        this.idempotency = idempotency;
        this.paymentService = paymentService;
        this.outbox = outbox;
    }

    /** Step 1 -> 2: Order Created -> charge -> Payment Processed / Payment Failed. */
    @KafkaListener(topics = Topics.ORDER_EVENTS, groupId = GROUP)
    @Transactional
    public void onOrderEvent(String payload) {
        OrderEvent event = codec.read(payload, OrderEvent.class);
        if (!idempotency.firstDelivery(event.messageId())) {
            return;
        }
        switch (event) {
            case OrderEvent.OrderCreated e -> {
                PaymentEvent result = switch (paymentService.charge(e.orderId(), e.customerId(), e.totalAmount())) {
                    case ChargeOutcome.Charged c -> PaymentEvent.PaymentProcessed.of(
                            e.orderId(), c.paymentId(), e.customerId(), e.totalAmount(), e.shippingAddress());
                    case ChargeOutcome.Declined d -> PaymentEvent.PaymentFailed.of(e.orderId(), d.reason());
                };
                outbox.publish(Topics.PAYMENT_EVENTS, result);
            }
        }
    }

    /** Compensation: Payment must itself know that a shipping failure means "refund". */
    @KafkaListener(topics = Topics.SHIPPING_EVENTS, groupId = GROUP)
    @Transactional
    public void onShippingEvent(String payload) {
        ShippingEvent event = codec.read(payload, ShippingEvent.class);
        if (!idempotency.firstDelivery(event.messageId())) {
            return;
        }
        switch (event) {
            case ShippingEvent.ShippingFailed e -> outbox.publish(Topics.PAYMENT_EVENTS,
                    PaymentEvent.PaymentRefunded.of(e.orderId(), paymentService.refund(e.orderId()).orElse(null)));
            case ShippingEvent.ShippingArranged e -> { /* nothing to do */ }
        }
    }
}
