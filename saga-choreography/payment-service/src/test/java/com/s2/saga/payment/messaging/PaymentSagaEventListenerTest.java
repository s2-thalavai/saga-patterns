package com.s2.saga.payment.messaging;

import com.s2.saga.common.contract.OrderEvent;
import com.s2.saga.common.contract.PaymentEvent;
import com.s2.saga.common.contract.SagaMessage;
import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.common.contract.ShippingEvent;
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

class PaymentSagaEventListenerTest {

    private final JsonCodec codec = TestJson.codec();
    private final IdempotencyGuard idempotency = mock(IdempotencyGuard.class);
    private final PaymentService paymentService = mock(PaymentService.class);
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final PaymentSagaEventListener listener = new PaymentSagaEventListener(codec, idempotency, paymentService, outbox);
    private final UUID orderId = UUID.randomUUID();
    private final ShippingAddress address = new ShippingAddress("12 MG Road", "Bengaluru", "560001");

    @BeforeEach
    void setUp() {
        when(idempotency.firstDelivery(any())).thenReturn(true);
    }

    private SagaMessage published() {
        ArgumentCaptor<SagaMessage> msg = ArgumentCaptor.forClass(SagaMessage.class);
        verify(outbox).publish(eq(Topics.PAYMENT_EVENTS), msg.capture());
        return msg.getValue();
    }

    @Test
    void orderCreatedChargesAndForwardsShippingAddress() {
        UUID paymentId = UUID.randomUUID();
        when(paymentService.charge(orderId, "C-1", new BigDecimal("10.00"))).thenReturn(new ChargeOutcome.Charged(paymentId));

        listener.onOrderEvent(codec.write(OrderEvent.OrderCreated.of(orderId, "C-1", new BigDecimal("10.00"), address)));

        assertThat(published()).isInstanceOfSatisfying(PaymentEvent.PaymentProcessed.class, e -> {
            assertThat(e.paymentId()).isEqualTo(paymentId);
            assertThat(e.shippingAddress()).isEqualTo(address);
        });
    }

    @Test
    void declinedChargePublishesPaymentFailed() {
        when(paymentService.charge(any(), any(), any())).thenReturn(new ChargeOutcome.Declined("no money"));

        listener.onOrderEvent(codec.write(OrderEvent.OrderCreated.of(orderId, "C-1", BigDecimal.TEN, address)));

        assertThat(published()).isInstanceOf(PaymentEvent.PaymentFailed.class);
    }

    @Test
    void shippingFailedTriggersRefund() {
        UUID paymentId = UUID.randomUUID();
        when(paymentService.refund(orderId)).thenReturn(Optional.of(paymentId));

        listener.onShippingEvent(codec.write(ShippingEvent.ShippingFailed.of(orderId, "bad pincode")));

        assertThat(published()).isInstanceOfSatisfying(PaymentEvent.PaymentRefunded.class,
                e -> assertThat(e.paymentId()).isEqualTo(paymentId));
    }

    @Test
    void shippingArrangedNeedsNoAction() {
        listener.onShippingEvent(codec.write(ShippingEvent.ShippingArranged.of(orderId, "TRK-1")));
        verifyNoInteractions(paymentService, outbox);
    }

    @Test
    void duplicateIsIgnored() {
        when(idempotency.firstDelivery(any())).thenReturn(false);
        listener.onOrderEvent(codec.write(OrderEvent.OrderCreated.of(orderId, "C-1", BigDecimal.TEN, address)));
        verifyNoInteractions(paymentService, outbox);
    }
}
