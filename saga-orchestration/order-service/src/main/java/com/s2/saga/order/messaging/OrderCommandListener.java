package com.s2.saga.order.messaging;

import com.s2.saga.common.contract.OrderCommand;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.IdempotencyGuard;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.order.app.OrderService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Step 7: the orchestrator tells the Order Service the final outcome of the saga. */
@Component
public class OrderCommandListener {

    private final JsonCodec codec;
    private final IdempotencyGuard idempotency;
    private final OrderService orderService;

    public OrderCommandListener(JsonCodec codec, IdempotencyGuard idempotency, OrderService orderService) {
        this.codec = codec;
        this.idempotency = idempotency;
        this.orderService = orderService;
    }

    @KafkaListener(topics = Topics.ORDER_COMMANDS, groupId = "order-service")
    @Transactional
    public void onCommand(String payload) {
        OrderCommand command = codec.read(payload, OrderCommand.class);
        if (!idempotency.firstDelivery(command.messageId())) {
            return;
        }
        switch (command) {
            case OrderCommand.CompleteOrder c -> orderService.completeOrder(c.orderId(), c.trackingNumber());
            case OrderCommand.CancelOrder c -> orderService.cancelOrder(c.orderId(), c.reason());
        }
    }
}
