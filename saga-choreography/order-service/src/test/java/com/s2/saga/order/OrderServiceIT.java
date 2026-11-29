package com.s2.saga.order;

import com.s2.saga.common.contract.OrderEvent;
import com.s2.saga.common.contract.PaymentEvent;
import com.s2.saga.common.contract.SagaMessage;
import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.common.contract.ShippingEvent;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.test.AbstractIntegrationTest;
import com.s2.saga.common.test.KafkaTestClient;
import com.s2.saga.order.api.CreateOrderRequest;
import com.s2.saga.order.app.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** The Order Service derives the order status purely from other services' events. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class OrderServiceIT extends AbstractIntegrationTest {

    @Autowired JsonCodec codec;
    @Autowired OrderService orderService;

    private final KafkaTestClient kafka = kafka();
    private final ShippingAddress address = new ShippingAddress("12 MG Road", "Bengaluru", "560001");

    private UUID placeOrder() {
        UUID orderId = orderService.placeOrder(new CreateOrderRequest("C-1001",
                List.of(new CreateOrderRequest.Item("SKU-1", 1, new BigDecimal("450.00"))),
                new CreateOrderRequest.Address("12 MG Road", "Bengaluru", "560001"))).id();
        kafka.awaitMessage(Topics.ORDER_EVENTS, orderId, "OrderCreated", TIMEOUT);
        return orderId;
    }

    private void send(String topic, SagaMessage message) {
        kafka.send(topic, message.orderId(), codec.write(message));
    }

    private void awaitStatus(UUID orderId, String status) {
        await().atMost(TIMEOUT).untilAsserted(() ->
                assertThat(orderService.findOrder(orderId).status()).isEqualTo(status));
    }

    @Test
    void placedOrderPublishesOrderCreated() {
        UUID orderId = placeOrder();
        var event = codec.read(kafka.awaitMessage(Topics.ORDER_EVENTS, orderId, "OrderCreated", TIMEOUT), OrderEvent.class);
        assertThat(event).isInstanceOfSatisfying(OrderEvent.OrderCreated.class,
                e -> assertThat(e.shippingAddress()).isEqualTo(address));
    }

    @Test
    void paymentThenShippingCompletesOrder() {
        UUID orderId = placeOrder();

        send(Topics.PAYMENT_EVENTS, PaymentEvent.PaymentProcessed.of(orderId, UUID.randomUUID(), "C-1001", new BigDecimal("450.00"), address));
        awaitStatus(orderId, "PAYMENT_CONFIRMED");

        send(Topics.SHIPPING_EVENTS, ShippingEvent.ShippingArranged.of(orderId, "TRK-IT"));
        awaitStatus(orderId, "COMPLETED");
    }

    @Test
    void shippingEventOvertakingPaymentEventStillEndsCompleted() {
        UUID orderId = placeOrder();

        send(Topics.SHIPPING_EVENTS, ShippingEvent.ShippingArranged.of(orderId, "TRK-IT"));
        awaitStatus(orderId, "COMPLETED");

        send(Topics.PAYMENT_EVENTS, PaymentEvent.PaymentProcessed.of(orderId, UUID.randomUUID(), "C-1001", new BigDecimal("450.00"), address));
        // give the late event time to be consumed, then check it did not move the order backwards
        await().pollDelay(java.time.Duration.ofSeconds(3)).atMost(TIMEOUT).untilAsserted(() ->
                assertThat(orderService.findOrder(orderId).status()).isEqualTo("COMPLETED"));
    }

    @Test
    void paymentFailedCancelsOrder() {
        UUID orderId = placeOrder();
        send(Topics.PAYMENT_EVENTS, PaymentEvent.PaymentFailed.of(orderId, "Insufficient balance"));
        awaitStatus(orderId, "CANCELLED");
    }

    @Test
    void shippingFailedCancelsOrder() {
        UUID orderId = placeOrder();
        send(Topics.PAYMENT_EVENTS, PaymentEvent.PaymentProcessed.of(orderId, UUID.randomUUID(), "C-1001", new BigDecimal("450.00"), address));
        send(Topics.SHIPPING_EVENTS, ShippingEvent.ShippingFailed.of(orderId, "Pincode 000000 is not serviceable"));
        awaitStatus(orderId, "CANCELLED");
        assertThat(orderService.findOrder(orderId).failureReason()).contains("Shipping failed");
    }
}
