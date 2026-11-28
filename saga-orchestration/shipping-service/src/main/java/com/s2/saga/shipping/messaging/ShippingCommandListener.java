package com.s2.saga.shipping.messaging;

import com.s2.saga.common.contract.ShippingCommand;
import com.s2.saga.common.contract.ShippingReply;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.IdempotencyGuard;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.messaging.OutboxPublisher;
import com.s2.saga.shipping.app.ShipmentOutcome;
import com.s2.saga.shipping.app.ShippingService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Step 5 -> 6. */
@Component
public class ShippingCommandListener {

    private final JsonCodec codec;
    private final IdempotencyGuard idempotency;
    private final ShippingService shippingService;
    private final OutboxPublisher outbox;

    public ShippingCommandListener(JsonCodec codec, IdempotencyGuard idempotency,
                                   ShippingService shippingService, OutboxPublisher outbox) {
        this.codec = codec;
        this.idempotency = idempotency;
        this.shippingService = shippingService;
        this.outbox = outbox;
    }

    @KafkaListener(topics = Topics.SHIPPING_COMMANDS, groupId = "shipping-service")
    @Transactional
    public void onCommand(String payload) {
        ShippingCommand command = codec.read(payload, ShippingCommand.class);
        if (!idempotency.firstDelivery(command.messageId())) {
            return;
        }

        ShippingReply reply = switch (command) {
            case ShippingCommand.InitiateShipping s -> switch (
                    shippingService.arrange(s.orderId(), s.customerId(), s.shippingAddress().pincode())) {
                case ShipmentOutcome.Arranged a -> ShippingReply.OrderShipped.of(s.orderId(), a.trackingNumber());
                case ShipmentOutcome.Rejected r -> ShippingReply.ShippingFailed.of(s.orderId(), r.reason());
            };
        };

        outbox.publish(Topics.SHIPPING_REPLIES, reply);
    }
}
