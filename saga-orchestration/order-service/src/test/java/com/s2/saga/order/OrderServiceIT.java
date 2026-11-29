package com.s2.saga.order;

import com.s2.saga.common.contract.OrderCommand;
import com.s2.saga.common.contract.OrderEvent;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.messaging.OutboxEventRepository;
import com.s2.saga.common.test.AbstractIntegrationTest;
import com.s2.saga.common.test.KafkaTestClient;
import com.s2.saga.order.api.CreateOrderRequest;
import com.s2.saga.order.api.OrderResponse;
import com.s2.saga.order.app.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class OrderServiceIT extends AbstractIntegrationTest {

    @Autowired JsonCodec codec;
    @Autowired OrderService orderService;
    @Autowired OutboxEventRepository outbox;

    private final KafkaTestClient kafka = kafka();

    private OrderResponse placeOrder() {
        return orderService.placeOrder(new CreateOrderRequest("C-1001",
                List.of(new CreateOrderRequest.Item("SKU-1", 3, new BigDecimal("150.00"))),
                new CreateOrderRequest.Address("12 MG Road", "Bengaluru", "560001")));
    }

    private void awaitStatus(UUID orderId, String status) {
        await().atMost(TIMEOUT).untilAsserted(() ->
                assertThat(orderService.findOrder(orderId).status()).isEqualTo(status));
    }

    @Test
    void placedOrderIsPersistedAndOrderCreatedIsRelayedThroughTheOutbox() {
        OrderResponse order = placeOrder();

        var event = codec.read(kafka.awaitMessage(Topics.ORDER_EVENTS, order.id(), "OrderCreated", TIMEOUT), OrderEvent.class);

        assertThat(event).isInstanceOfSatisfying(OrderEvent.OrderCreated.class,
                e -> assertThat(e.totalAmount()).isEqualByComparingTo("450.00"));
        assertThat(orderService.findOrder(order.id()).items()).hasSize(1);
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(outbox.findAll())
                .filteredOn(e -> e.getAggregateId().equals(order.id()))
                .singleElement()
                .satisfies(e -> assertThat(e.getPublishedAt()).isNotNull()));
    }

    @Test
    void completeOrderCommandCompletesTheOrder() {
        UUID orderId = placeOrder().id();

        kafka.send(Topics.ORDER_COMMANDS, orderId, codec.write(OrderCommand.CompleteOrder.of(orderId, "TRK-IT")));

        awaitStatus(orderId, "COMPLETED");
        assertThat(orderService.findOrder(orderId).trackingNumber()).isEqualTo("TRK-IT");
    }

    @Test
    void cancelOrderCommandCancelsTheOrder() {
        UUID orderId = placeOrder().id();

        kafka.send(Topics.ORDER_COMMANDS, orderId, codec.write(OrderCommand.CancelOrder.of(orderId, "Insufficient balance")));

        awaitStatus(orderId, "CANCELLED");
        assertThat(orderService.findOrder(orderId).failureReason()).isEqualTo("Insufficient balance");
    }
}
