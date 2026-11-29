package com.s2.saga.payment;

import com.s2.saga.common.contract.PaymentCommand;
import com.s2.saga.common.contract.PaymentReply;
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

/** payment-service with real Postgres (Flyway-seeded wallets) and real Kafka. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class PaymentServiceIT extends AbstractIntegrationTest {

    @Autowired JsonCodec codec;
    @Autowired CustomerWalletRepository wallets;
    @Autowired PaymentRepository payments;

    private final KafkaTestClient kafka = kafka();

    private BigDecimal balance(String customerId) {
        return wallets.findById(customerId).orElseThrow().getBalance();
    }

    private void send(PaymentCommand command) {
        kafka.send(Topics.PAYMENT_COMMANDS, command.orderId(), codec.write(command));
    }

    @Test
    void processPaymentDebitsWalletAndRepliesCompleted() {
        BigDecimal before = balance("C-1001");
        UUID orderId = UUID.randomUUID();

        send(PaymentCommand.ProcessPayment.of(orderId, "C-1001", new BigDecimal("100.00")));

        var reply = codec.read(kafka.awaitMessage(Topics.PAYMENT_REPLIES, orderId, "PaymentCompleted", TIMEOUT), PaymentReply.class);
        assertThat(reply).isInstanceOf(PaymentReply.PaymentCompleted.class);
        assertThat(payments.findByOrderId(orderId).orElseThrow().getStatus()).isEqualTo(PaymentStatus.CHARGED);
        assertThat(balance("C-1001")).isEqualByComparingTo(before.subtract(new BigDecimal("100.00")));
    }

    @Test
    void insufficientBalanceRepliesFailedAndLeavesWalletUntouched() {
        BigDecimal before = balance("C-1002");
        UUID orderId = UUID.randomUUID();

        send(PaymentCommand.ProcessPayment.of(orderId, "C-1002", before.add(BigDecimal.ONE)));

        var reply = codec.read(kafka.awaitMessage(Topics.PAYMENT_REPLIES, orderId, "PaymentFailed", TIMEOUT), PaymentReply.class);
        assertThat(((PaymentReply.PaymentFailed) reply).reason()).contains("Insufficient balance");
        assertThat(payments.findByOrderId(orderId).orElseThrow().getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(balance("C-1002")).isEqualByComparingTo(before);
    }

    @Test
    void refundRestoresBalance() {
        BigDecimal before = balance("C-1001");
        UUID orderId = UUID.randomUUID();
        send(PaymentCommand.ProcessPayment.of(orderId, "C-1001", new BigDecimal("250.00")));
        kafka.awaitMessage(Topics.PAYMENT_REPLIES, orderId, "PaymentCompleted", TIMEOUT);

        send(PaymentCommand.RefundPayment.of(orderId, "shipping failed"));

        kafka.awaitMessage(Topics.PAYMENT_REPLIES, orderId, "PaymentRefunded", TIMEOUT);
        assertThat(payments.findByOrderId(orderId).orElseThrow().getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(balance("C-1001")).isEqualByComparingTo(before);
    }

    @Test
    void redeliveredCommandIsProcessedExactlyOnce() {
        BigDecimal before = balance("C-1001");
        UUID orderId = UUID.randomUUID();
        var command = PaymentCommand.ProcessPayment.of(orderId, "C-1001", new BigDecimal("75.00"));

        send(command);
        send(command); // same messageId: simulates Kafka redelivery

        kafka.awaitMessage(Topics.PAYMENT_REPLIES, orderId, "PaymentCompleted", TIMEOUT);
        assertThat(kafka.allMessages(Topics.PAYMENT_REPLIES, orderId, "PaymentCompleted", Duration.ofSeconds(5))).hasSize(1);
        assertThat(balance("C-1001")).isEqualByComparingTo(before.subtract(new BigDecimal("75.00")));
    }

    @Test
    void poisonMessageDoesNotBlockTheListener() {
        UUID orderId = UUID.randomUUID();
        kafka.send(Topics.PAYMENT_COMMANDS, orderId, "this is not json");

        send(PaymentCommand.ProcessPayment.of(orderId, "C-1001", new BigDecimal("1.00")));

        kafka.awaitMessage(Topics.PAYMENT_REPLIES, orderId, "PaymentCompleted", TIMEOUT);
    }
}
