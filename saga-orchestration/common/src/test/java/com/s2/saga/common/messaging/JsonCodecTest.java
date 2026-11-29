package com.s2.saga.common.messaging;

import com.s2.saga.common.contract.OrderCommand;
import com.s2.saga.common.contract.OrderEvent;
import com.s2.saga.common.contract.PaymentCommand;
import com.s2.saga.common.contract.PaymentReply;
import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.common.contract.ShippingCommand;
import com.s2.saga.common.contract.ShippingReply;
import com.s2.saga.common.test.TestJson;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Every message on the wire must survive a JSON round trip as the right sealed subtype. */
class JsonCodecTest {

    private final JsonCodec codec = TestJson.codec();
    private final UUID orderId = UUID.randomUUID();
    private final ShippingAddress address = new ShippingAddress("12 MG Road", "Bengaluru", "560001");

    private <T> void roundTrips(T message, Class<? super T> baseType, String typeName) {
        String json = codec.write(message);
        assertThat(json).contains("\"type\":\"" + typeName + "\"");
        assertThat(codec.read(json, baseType)).isEqualTo(message);
    }

    @Test
    void orderMessages() {
        roundTrips(OrderEvent.OrderCreated.of(orderId, "C-1001", new BigDecimal("450.00"), address), OrderEvent.class, "OrderCreated");
        roundTrips(OrderCommand.CompleteOrder.of(orderId, "TRK-1"), OrderCommand.class, "CompleteOrder");
        roundTrips(OrderCommand.CancelOrder.of(orderId, "reason"), OrderCommand.class, "CancelOrder");
    }

    @Test
    void paymentMessages() {
        roundTrips(PaymentCommand.ProcessPayment.of(orderId, "C-1001", new BigDecimal("450.00")), PaymentCommand.class, "ProcessPayment");
        roundTrips(PaymentCommand.RefundPayment.of(orderId, "reason"), PaymentCommand.class, "RefundPayment");
        roundTrips(PaymentReply.PaymentCompleted.of(orderId, UUID.randomUUID()), PaymentReply.class, "PaymentCompleted");
        roundTrips(PaymentReply.PaymentFailed.of(orderId, "no money"), PaymentReply.class, "PaymentFailed");
        roundTrips(PaymentReply.PaymentRefunded.of(orderId, UUID.randomUUID()), PaymentReply.class, "PaymentRefunded");
    }

    @Test
    void shippingMessages() {
        roundTrips(ShippingCommand.InitiateShipping.of(orderId, "C-1001", address), ShippingCommand.class, "InitiateShipping");
        roundTrips(ShippingReply.OrderShipped.of(orderId, "TRK-1"), ShippingReply.class, "OrderShipped");
        roundTrips(ShippingReply.ShippingFailed.of(orderId, "bad pincode"), ShippingReply.class, "ShippingFailed");
    }

    @Test
    void refundWithoutPaymentIdIsAllowed() {
        roundTrips(PaymentReply.PaymentRefunded.of(orderId, null), PaymentReply.class, "PaymentRefunded");
    }

    @Test
    void garbageIsNonRetryable() {
        assertThatThrownBy(() -> codec.read("not json", PaymentCommand.class))
                .isInstanceOf(NonRetryableMessageException.class);
        assertThatThrownBy(() -> codec.read("{\"type\":\"Unknown\"}", PaymentCommand.class))
                .isInstanceOf(NonRetryableMessageException.class);
    }
}
