package com.s2.saga.order.messaging;

import com.s2.saga.common.contract.OrderCommand;
import com.s2.saga.common.messaging.IdempotencyGuard;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.test.TestJson;
import com.s2.saga.order.app.OrderService;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrderCommandListenerTest {

    private final JsonCodec codec = TestJson.codec();
    private final IdempotencyGuard idempotency = mock(IdempotencyGuard.class);
    private final OrderService orderService = mock(OrderService.class);
    private final OrderCommandListener listener = new OrderCommandListener(codec, idempotency, orderService);
    private final UUID orderId = UUID.randomUUID();

    @Test
    void completeOrderCommandCompletesOrder() {
        when(idempotency.firstDelivery(any())).thenReturn(true);
        listener.onCommand(codec.write(OrderCommand.CompleteOrder.of(orderId, "TRK-1")));
        verify(orderService).completeOrder(orderId, "TRK-1");
    }

    @Test
    void cancelOrderCommandCancelsOrder() {
        when(idempotency.firstDelivery(any())).thenReturn(true);
        listener.onCommand(codec.write(OrderCommand.CancelOrder.of(orderId, "no money")));
        verify(orderService).cancelOrder(orderId, "no money");
    }

    @Test
    void duplicateIsIgnored() {
        when(idempotency.firstDelivery(any())).thenReturn(false);
        listener.onCommand(codec.write(OrderCommand.CancelOrder.of(orderId, "no money")));
        verifyNoInteractions(orderService);
    }
}
