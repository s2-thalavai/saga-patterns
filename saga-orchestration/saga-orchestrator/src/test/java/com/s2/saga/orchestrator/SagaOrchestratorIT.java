package com.s2.saga.orchestrator;

import com.s2.saga.common.contract.OrderEvent;
import com.s2.saga.common.contract.PaymentReply;
import com.s2.saga.common.contract.SagaMessage;
import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.common.contract.ShippingReply;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.test.AbstractIntegrationTest;
import com.s2.saga.common.test.KafkaTestClient;
import com.s2.saga.orchestrator.domain.SagaInstanceRepository;
import com.s2.saga.orchestrator.domain.SagaState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Drives the real orchestrator through whole sagas. The test plays the role of the participants:
 * it waits for each command the orchestrator sends and answers with the participant's reply.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class SagaOrchestratorIT extends AbstractIntegrationTest {

    @Autowired JsonCodec codec;
    @Autowired SagaInstanceRepository sagas;

    private final KafkaTestClient kafka = kafka();

    private void send(String topic, SagaMessage message) {
        kafka.send(topic, message.orderId(), codec.write(message));
    }

    private UUID startSaga() {
        UUID orderId = UUID.randomUUID();
        send(Topics.ORDER_EVENTS, OrderEvent.OrderCreated.of(orderId, "C-1001", new BigDecimal("450.00"),
                new ShippingAddress("12 MG Road", "Bengaluru", "560001")));
        kafka.awaitMessage(Topics.PAYMENT_COMMANDS, orderId, "ProcessPayment", TIMEOUT);
        return orderId;
    }

    private void awaitState(UUID orderId, SagaState state) {
        await().atMost(TIMEOUT).untilAsserted(() ->
                assertThat(sagas.findByOrderId(orderId).orElseThrow().getState()).isEqualTo(state));
    }

    @Test
    void happyPath() {
        UUID orderId = startSaga();

        send(Topics.PAYMENT_REPLIES, PaymentReply.PaymentCompleted.of(orderId, UUID.randomUUID()));
        kafka.awaitMessage(Topics.SHIPPING_COMMANDS, orderId, "InitiateShipping", TIMEOUT);

        send(Topics.SHIPPING_REPLIES, ShippingReply.OrderShipped.of(orderId, "TRK-IT"));
        kafka.awaitMessage(Topics.ORDER_COMMANDS, orderId, "CompleteOrder", TIMEOUT);

        awaitState(orderId, SagaState.COMPLETED);
    }

    @Test
    void paymentFailureCancelsOrderWithoutCompensation() {
        UUID orderId = startSaga();

        send(Topics.PAYMENT_REPLIES, PaymentReply.PaymentFailed.of(orderId, "Insufficient balance"));

        kafka.awaitMessage(Topics.ORDER_COMMANDS, orderId, "CancelOrder", TIMEOUT);
        awaitState(orderId, SagaState.FAILED);
        assertThat(kafka.allMessages(Topics.SHIPPING_COMMANDS, orderId, "InitiateShipping", Duration.ofSeconds(2))).isEmpty();
    }

    @Test
    void shippingFailureRefundsPaymentThenCancelsOrder() {
        UUID orderId = startSaga();
        send(Topics.PAYMENT_REPLIES, PaymentReply.PaymentCompleted.of(orderId, UUID.randomUUID()));
        kafka.awaitMessage(Topics.SHIPPING_COMMANDS, orderId, "InitiateShipping", TIMEOUT);

        send(Topics.SHIPPING_REPLIES, ShippingReply.ShippingFailed.of(orderId, "Pincode 000000 is not serviceable"));
        kafka.awaitMessage(Topics.PAYMENT_COMMANDS, orderId, "RefundPayment", TIMEOUT);
        awaitState(orderId, SagaState.COMPENSATING);

        send(Topics.PAYMENT_REPLIES, PaymentReply.PaymentRefunded.of(orderId, UUID.randomUUID()));
        kafka.awaitMessage(Topics.ORDER_COMMANDS, orderId, "CancelOrder", TIMEOUT);
        awaitState(orderId, SagaState.COMPENSATED);
    }

    @Test
    void duplicateOrderCreatedStartsOnlyOneSaga() {
        UUID orderId = UUID.randomUUID();
        var event = OrderEvent.OrderCreated.of(orderId, "C-1001", BigDecimal.TEN, new ShippingAddress("a", "b", "560001"));
        send(Topics.ORDER_EVENTS, event);
        send(Topics.ORDER_EVENTS, event);

        kafka.awaitMessage(Topics.PAYMENT_COMMANDS, orderId, "ProcessPayment", TIMEOUT);
        assertThat(kafka.allMessages(Topics.PAYMENT_COMMANDS, orderId, "ProcessPayment", Duration.ofSeconds(5))).hasSize(1);
        assertThat(sagas.findByOrderId(orderId)).isPresent();
    }
}
