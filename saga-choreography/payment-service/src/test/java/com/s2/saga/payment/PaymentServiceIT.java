package com.s2.saga.payment;

import com.s2.saga.common.contract.OrderEvent;
import com.s2.saga.common.contract.PaymentEvent;
import com.s2.saga.common.contract.SagaMessage;
import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.common.contract.ShippingEvent;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.test.AbstractIntegrationTest;
import com.s2.saga.common.test.KafkaTestClient;
import com.s2.saga.payment.domain.CustomerWalletRepository;
import com.s2.saga.payment.domain.PaymentRepository;
import com.s2.saga.payment.domain.PaymentStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class PaymentServiceIT extends AbstractIntegrationTest {

    @Autowired JsonCodec codec;
    @Autowired CustomerWalletRepository wallets;
    @Autowired PaymentRepository payments;

    private final KafkaTestClient kafka = kafka();
    private final ShippingAddress address = new ShippingAddress("12 MG Road", "Bengaluru", "560001");

    private BigDecimal balance(String customerId) {
        return wallets.findById(customerId).orElseThrow().getBalance();
    }

    private void send(String topic, SagaMessage message) {
        kafka.send(topic, message.orderId(), codec.write(message));
    }

    @Test
    void orderCreatedIsChargedAndPaymentProcessedCarriesTheAddress() {
        BigDecimal before = balance("C-1001");
        UUID orderId = UUID.randomUUID();

        send(Topics.ORDER_EVENTS, OrderEvent.OrderCreated.of(orderId, "C-1001", new BigDecimal("120.00"), address));

        var event = codec.read(kafka.awaitMessage(Topics.PAYMENT_EVENTS, orderId, "PaymentProcessed", TIMEOUT), PaymentEvent.class);
        assertThat(event).isInstanceOfSatisfying(PaymentEvent.PaymentProcessed.class,
                e -> assertThat(e.shippingAddress()).isEqualTo(address));
        assertThat(balance("C-1001")).isEqualByComparingTo(before.subtract(new BigDecimal("120.00")));
    }

    @Test
    void insufficientBalancePublishesPaymentFailed() {
        UUID orderId = UUID.randomUUID();
        send(Topics.ORDER_EVENTS, OrderEvent.OrderCreated.of(orderId, "C-1002", balance("C-1002").add(BigDecimal.ONE), address));

        kafka.awaitMessage(Topics.PAYMENT_EVENTS, orderId, "PaymentFailed", TIMEOUT);
        assertThat(payments.findByOrderId(orderId).orElseThrow().getStatus()).isEqualTo(PaymentStatus.FAILED);
    }

    @Test
    void shippingFailedTriggersRefund() {
        BigDecimal before = balance("C-1001");
        UUID orderId = UUID.randomUUID();
        send(Topics.ORDER_EVENTS, OrderEvent.OrderCreated.of(orderId, "C-1001", new BigDecimal("300.00"), address));
        kafka.awaitMessage(Topics.PAYMENT_EVENTS, orderId, "PaymentProcessed", TIMEOUT);

        send(Topics.SHIPPING_EVENTS, ShippingEvent.ShippingFailed.of(orderId, "Pincode 000000 is not serviceable"));

        kafka.awaitMessage(Topics.PAYMENT_EVENTS, orderId, "PaymentRefunded", TIMEOUT);
        assertThat(payments.findByOrderId(orderId).orElseThrow().getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(balance("C-1001")).isEqualByComparingTo(before);
    }

    @Test
    void shippingArrangedDoesNotRefund() {
        UUID orderId = UUID.randomUUID();
        send(Topics.ORDER_EVENTS, OrderEvent.OrderCreated.of(orderId, "C-1001", new BigDecimal("5.00"), address));
        kafka.awaitMessage(Topics.PAYMENT_EVENTS, orderId, "PaymentProcessed", TIMEOUT);

        send(Topics.SHIPPING_EVENTS, ShippingEvent.ShippingArranged.of(orderId, "TRK-IT"));

        assertThat(kafka.allMessages(Topics.PAYMENT_EVENTS, orderId, "PaymentRefunded", Duration.ofSeconds(3))).isEmpty();
        assertThat(payments.findByOrderId(orderId).orElseThrow().getStatus()).isEqualTo(PaymentStatus.CHARGED);
    }

    @Test
    void redeliveredOrderCreatedChargesOnce() {
        BigDecimal before = balance("C-1001");
        UUID orderId = UUID.randomUUID();
        var event = OrderEvent.OrderCreated.of(orderId, "C-1001", new BigDecimal("40.00"), address);
        send(Topics.ORDER_EVENTS, event);
        send(Topics.ORDER_EVENTS, event);

        kafka.awaitMessage(Topics.PAYMENT_EVENTS, orderId, "PaymentProcessed", TIMEOUT);
        assertThat(kafka.allMessages(Topics.PAYMENT_EVENTS, orderId, "PaymentProcessed", Duration.ofSeconds(5))).hasSize(1);
        assertThat(balance("C-1001")).isEqualByComparingTo(before.subtract(new BigDecimal("40.00")));
    }
}
