package com.s2.saga.shipping.messaging;

import com.s2.saga.common.contract.PaymentEvent;
import com.s2.saga.common.contract.SagaMessage;
import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.common.contract.ShippingEvent;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.IdempotencyGuard;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.messaging.OutboxPublisher;
import com.s2.saga.common.test.TestJson;
import com.s2.saga.shipping.app.ShipmentOutcome;
import com.s2.saga.shipping.app.ShippingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ShippingSagaEventListenerTest {

    private final JsonCodec codec = TestJson.codec();
    private final IdempotencyGuard idempotency = mock(IdempotencyGuard.class);
    private final ShippingService shippingService = mock(ShippingService.class);
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final ShippingSagaEventListener listener = new ShippingSagaEventListener(codec, idempotency, shippingService, outbox);
    private final UUID orderId = UUID.randomUUID();
    private final ShippingAddress address = new ShippingAddress("12 MG Road", "Bengaluru", "560001");

    @BeforeEach
    void setUp() {
        when(idempotency.firstDelivery(any())).thenReturn(true);
    }

    private String paymentProcessed() {
        return codec.write(PaymentEvent.PaymentProcessed.of(orderId, UUID.randomUUID(), "C-1", BigDecimal.TEN, address));
    }

    private SagaMessage published() {
        ArgumentCaptor<SagaMessage> msg = ArgumentCaptor.forClass(SagaMessage.class);
        verify(outbox).publish(eq(Topics.SHIPPING_EVENTS), msg.capture());
        return msg.getValue();
    }

    @Test
    void paymentProcessedArrangesShipment() {
        when(shippingService.arrange(orderId, "C-1", "560001")).thenReturn(new ShipmentOutcome.Arranged("TRK-1"));

        listener.onPaymentEvent(paymentProcessed());

        assertThat(published()).isInstanceOfSatisfying(ShippingEvent.ShippingArranged.class,
                e -> assertThat(e.trackingNumber()).isEqualTo("TRK-1"));
    }

    @Test
    void rejectedShipmentPublishesShippingFailed() {
        when(shippingService.arrange(any(), any(), any())).thenReturn(new ShipmentOutcome.Rejected("bad pincode"));

        listener.onPaymentEvent(paymentProcessed());

        assertThat(published()).isInstanceOf(ShippingEvent.ShippingFailed.class);
    }

    @Test
    void otherPaymentEventsAreIgnored() {
        listener.onPaymentEvent(codec.write(PaymentEvent.PaymentFailed.of(orderId, "no money")));
        listener.onPaymentEvent(codec.write(PaymentEvent.PaymentRefunded.of(orderId, UUID.randomUUID())));
        verifyNoInteractions(shippingService, outbox);
    }

    @Test
    void duplicateIsIgnored() {
        when(idempotency.firstDelivery(any())).thenReturn(false);
        listener.onPaymentEvent(paymentProcessed());
        verifyNoInteractions(shippingService, outbox);
    }
}
