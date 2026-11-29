package com.s2.saga.order.messaging;

import com.s2.saga.common.contract.PaymentEvent;
import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.common.contract.ShippingEvent;
import com.s2.saga.common.messaging.IdempotencyGuard;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.test.TestJson;
import com.s2.saga.order.app.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrderSagaEventListenerTest {

    private final JsonCodec codec = TestJson.codec();
    private final IdempotencyGuard idempotency = mock(IdempotencyGuard.class);
    private final OrderService orderService = mock(OrderService.class);
    private final OrderSagaEventListener listener = new OrderSagaEventListener(codec, idempotency, orderService);
    private final UUID orderId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(idempotency.firstDelivery(any())).thenReturn(true);
    }

    @Test
    void paymentProcessedConfirmsPayment() {
        listener.onPaymentEvent(codec.write(PaymentEvent.PaymentProcessed.of(orderId, UUID.randomUUID(), "C-1",
                BigDecimal.TEN, new ShippingAddress("a", "b", "560001"))));
        verify(orderService).confirmPayment(orderId);
    }

    @Test
    void paymentFailedCancelsOrder() {
        listener.onPaymentEvent(codec.write(PaymentEvent.PaymentFailed.of(orderId, "no money")));
        verify(orderService).cancelOrder(eq(orderId), contains("no money"));
    }

    @Test
    void paymentRefundedNeedsNoAction() {
        listener.onPaymentEvent(codec.write(PaymentEvent.PaymentRefunded.of(orderId, UUID.randomUUID())));
        verifyNoInteractions(orderService);
    }

    @Test
    void shippingArrangedCompletesOrder() {
        listener.onShippingEvent(codec.write(ShippingEvent.ShippingArranged.of(orderId, "TRK-1")));
        verify(orderService).completeOrder(orderId, "TRK-1");
    }

    @Test
    void shippingFailedCancelsOrder() {
        listener.onShippingEvent(codec.write(ShippingEvent.ShippingFailed.of(orderId, "bad pincode")));
        verify(orderService).cancelOrder(eq(orderId), contains("bad pincode"));
    }

    @Test
    void duplicateIsIgnored() {
        when(idempotency.firstDelivery(any())).thenReturn(false);
        listener.onShippingEvent(codec.write(ShippingEvent.ShippingArranged.of(orderId, "TRK-1")));
        verifyNoInteractions(orderService);
    }
}
