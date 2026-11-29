package com.s2.saga.payment.messaging;

import com.s2.saga.common.contract.PaymentCommand;
import com.s2.saga.common.contract.PaymentReply;
import com.s2.saga.common.contract.SagaMessage;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.IdempotencyGuard;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.messaging.OutboxPublisher;
import com.s2.saga.common.test.TestJson;
import com.s2.saga.payment.app.ChargeOutcome;
import com.s2.saga.payment.app.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PaymentCommandListenerTest {

    private final JsonCodec codec = TestJson.codec();
    private final IdempotencyGuard idempotency = mock(IdempotencyGuard.class);
    private final PaymentService paymentService = mock(PaymentService.class);
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final PaymentCommandListener listener = new PaymentCommandListener(codec, idempotency, paymentService, outbox);
    private final UUID orderId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(idempotency.firstDelivery(any())).thenReturn(true);
    }

    private SagaMessage publishedReply() {
        ArgumentCaptor<SagaMessage> reply = ArgumentCaptor.forClass(SagaMessage.class);
        verify(outbox).publish(eq(Topics.PAYMENT_REPLIES), reply.capture());
        return reply.getValue();
    }

    @Test
    void successfulChargeRepliesPaymentCompleted() {
        UUID paymentId = UUID.randomUUID();
        when(paymentService.charge(orderId, "C-1", new BigDecimal("10.00"))).thenReturn(new ChargeOutcome.Charged(paymentId));

        listener.onCommand(codec.write(PaymentCommand.ProcessPayment.of(orderId, "C-1", new BigDecimal("10.00"))));

        assertThat(publishedReply()).isInstanceOfSatisfying(PaymentReply.PaymentCompleted.class, r -> {
            assertThat(r.orderId()).isEqualTo(orderId);
            assertThat(r.paymentId()).isEqualTo(paymentId);
        });
    }

    @Test
    void declinedChargeRepliesPaymentFailed() {
        when(paymentService.charge(any(), any(), any())).thenReturn(new ChargeOutcome.Declined("no money"));

        listener.onCommand(codec.write(PaymentCommand.ProcessPayment.of(orderId, "C-1", BigDecimal.TEN)));

        assertThat(publishedReply()).isInstanceOfSatisfying(PaymentReply.PaymentFailed.class,
                r -> assertThat(r.reason()).isEqualTo("no money"));
    }

    @Test
    void refundRepliesPaymentRefunded() {
        UUID paymentId = UUID.randomUUID();
        when(paymentService.refund(orderId)).thenReturn(Optional.of(paymentId));

        listener.onCommand(codec.write(PaymentCommand.RefundPayment.of(orderId, "shipping failed")));

        assertThat(publishedReply()).isInstanceOfSatisfying(PaymentReply.PaymentRefunded.class,
                r -> assertThat(r.paymentId()).isEqualTo(paymentId));
    }

    @Test
    void duplicateCommandIsIgnored() {
        when(idempotency.firstDelivery(any())).thenReturn(false);

        listener.onCommand(codec.write(PaymentCommand.ProcessPayment.of(orderId, "C-1", BigDecimal.TEN)));

        verifyNoInteractions(paymentService, outbox);
    }
}
