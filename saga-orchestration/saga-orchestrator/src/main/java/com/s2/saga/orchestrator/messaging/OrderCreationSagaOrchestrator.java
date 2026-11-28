package com.s2.saga.orchestrator.messaging;

import com.s2.saga.common.contract.OrderCommand;
import com.s2.saga.common.contract.OrderEvent;
import com.s2.saga.common.contract.PaymentCommand;
import com.s2.saga.common.contract.PaymentReply;
import com.s2.saga.common.contract.ShippingCommand;
import com.s2.saga.common.contract.ShippingReply;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.IdempotencyGuard;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.messaging.OutboxPublisher;
import com.s2.saga.orchestrator.domain.SagaInstance;
import com.s2.saga.orchestrator.domain.SagaInstanceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * "Order Creation Saga Orchestration" box from the diagram. All workflow logic lives here:
 * which step comes next and what to compensate. Participants only execute commands.
 *
 * Each handler: (1) de-dup, (2) transition the persisted state machine, (3) stage the next
 * command in the outbox - all in one DB transaction.
 */
@Component
public class OrderCreationSagaOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(OrderCreationSagaOrchestrator.class);
    private static final String GROUP = "saga-orchestrator";

    private final JsonCodec codec;
    private final IdempotencyGuard idempotency;
    private final SagaInstanceRepository sagas;
    private final OutboxPublisher outbox;

    public OrderCreationSagaOrchestrator(JsonCodec codec, IdempotencyGuard idempotency,
                                         SagaInstanceRepository sagas, OutboxPublisher outbox) {
        this.codec = codec;
        this.idempotency = idempotency;
        this.sagas = sagas;
        this.outbox = outbox;
    }

    /** Step 2 -> 3: saga triggered, start with payment. */
    @KafkaListener(topics = Topics.ORDER_EVENTS, groupId = GROUP)
    @Transactional
    public void onOrderEvent(String payload) {
        OrderEvent event = codec.read(payload, OrderEvent.class);
        if (!idempotency.firstDelivery(event.messageId())) {
            return;
        }
        switch (event) {
            case OrderEvent.OrderCreated e -> {
                if (sagas.existsByOrderId(e.orderId())) {
                    log.warn("Saga already exists for order {}, ignoring", e.orderId());
                    return;
                }
                SagaInstance saga = sagas.save(
                        SagaInstance.start(e.orderId(), e.customerId(), e.totalAmount(), e.shippingAddress()));
                outbox.publish(Topics.PAYMENT_COMMANDS,
                        PaymentCommand.ProcessPayment.of(saga.getOrderId(), saga.getCustomerId(), saga.getAmount()));
                log.info("[saga {}] started -> ProcessPayment", e.orderId());
            }
        }
    }

    /** Step 4 -> 5 (or terminate / finish compensation). */
    @KafkaListener(topics = Topics.PAYMENT_REPLIES, groupId = GROUP)
    @Transactional
    public void onPaymentReply(String payload) {
        PaymentReply reply = codec.read(payload, PaymentReply.class);
        if (!idempotency.firstDelivery(reply.messageId())) {
            return;
        }
        SagaInstance saga = load(reply.orderId());

        switch (reply) {
            case PaymentReply.PaymentCompleted r -> {
                saga.paymentCompleted(r.paymentId());
                outbox.publish(Topics.SHIPPING_COMMANDS, ShippingCommand.InitiateShipping.of(
                        saga.getOrderId(), saga.getCustomerId(), saga.getShippingAddress()));
                log.info("[saga {}] payment completed -> InitiateShipping", saga.getOrderId());
            }
            case PaymentReply.PaymentFailed r -> {
                // Nothing to compensate: payment was the first step with side effects.
                saga.paymentFailed(r.reason());
                outbox.publish(Topics.ORDER_COMMANDS, OrderCommand.CancelOrder.of(saga.getOrderId(), r.reason()));
                log.info("[saga {}] payment failed -> CancelOrder", saga.getOrderId());
            }
            case PaymentReply.PaymentRefunded r -> {
                saga.paymentRefunded();
                outbox.publish(Topics.ORDER_COMMANDS, OrderCommand.CancelOrder.of(
                        saga.getOrderId(), "Shipping failed (" + saga.getFailureReason() + "); payment refunded"));
                log.info("[saga {}] compensation done -> CancelOrder", saga.getOrderId());
            }
        }
    }

    /** Step 6 -> 7 (or start compensation). */
    @KafkaListener(topics = Topics.SHIPPING_REPLIES, groupId = GROUP)
    @Transactional
    public void onShippingReply(String payload) {
        ShippingReply reply = codec.read(payload, ShippingReply.class);
        if (!idempotency.firstDelivery(reply.messageId())) {
            return;
        }
        SagaInstance saga = load(reply.orderId());

        switch (reply) {
            case ShippingReply.OrderShipped r -> {
                saga.shipped(r.trackingNumber());
                outbox.publish(Topics.ORDER_COMMANDS, OrderCommand.CompleteOrder.of(saga.getOrderId(), r.trackingNumber()));
                log.info("[saga {}] shipped -> CompleteOrder", saga.getOrderId());
            }
            case ShippingReply.ShippingFailed r -> {
                saga.shippingFailed(r.reason());
                outbox.publish(Topics.PAYMENT_COMMANDS, PaymentCommand.RefundPayment.of(saga.getOrderId(), r.reason()));
                log.info("[saga {}] shipping failed -> RefundPayment (compensating)", saga.getOrderId());
            }
        }
    }

    private SagaInstance load(UUID orderId) {
        return sagas.findByOrderId(orderId)
                .orElseThrow(() -> new IllegalStateException("No saga for order " + orderId));
    }
}
