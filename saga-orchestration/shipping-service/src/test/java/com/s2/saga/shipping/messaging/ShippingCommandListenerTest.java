package com.s2.saga.shipping.messaging;

import com.s2.saga.common.contract.SagaMessage;
import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.common.contract.ShippingCommand;
import com.s2.saga.common.contract.ShippingReply;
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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ShippingCommandListenerTest {

    private final JsonCodec codec = TestJson.codec();
    private final IdempotencyGuard idempotency = mock(IdempotencyGuard.class);
    private final ShippingService shippingService = mock(ShippingService.class);
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final ShippingCommandListener listener = new ShippingCommandListener(codec, idempotency, shippingService, outbox);
    private final UUID orderId = UUID.randomUUID();
    private final ShippingAddress address = new ShippingAddress("12 MG Road", "Bengaluru", "560001");

    @BeforeEach
    void setUp() {
        when(idempotency.firstDelivery(any())).thenReturn(true);
    }

    private SagaMessage publishedReply() {
        ArgumentCaptor<SagaMessage> reply = ArgumentCaptor.forClass(SagaMessage.class);
        verify(outbox).publish(eq(Topics.SHIPPING_REPLIES), reply.capture());
        return reply.getValue();
    }

    @Test
    void arrangedShipmentRepliesOrderShipped() {
        when(shippingService.arrange(orderId, "C-1", "560001")).thenReturn(new ShipmentOutcome.Arranged("TRK-1"));

        listener.onCommand(codec.write(ShippingCommand.InitiateShipping.of(orderId, "C-1", address)));

        assertThat(publishedReply()).isInstanceOfSatisfying(ShippingReply.OrderShipped.class,
                r -> assertThat(r.trackingNumber()).isEqualTo("TRK-1"));
    }

    @Test
    void rejectedShipmentRepliesShippingFailed() {
        when(shippingService.arrange(any(), any(), any())).thenReturn(new ShipmentOutcome.Rejected("bad pincode"));

        listener.onCommand(codec.write(ShippingCommand.InitiateShipping.of(orderId, "C-1", address)));

        assertThat(publishedReply()).isInstanceOfSatisfying(ShippingReply.ShippingFailed.class,
                r -> assertThat(r.reason()).isEqualTo("bad pincode"));
    }

    @Test
    void duplicateCommandIsIgnored() {
        when(idempotency.firstDelivery(any())).thenReturn(false);

        listener.onCommand(codec.write(ShippingCommand.InitiateShipping.of(orderId, "C-1", address)));

        verifyNoInteractions(shippingService, outbox);
    }
}
