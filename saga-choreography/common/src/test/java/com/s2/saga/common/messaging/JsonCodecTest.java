package com.s2.saga.common.messaging;

import com.s2.saga.common.contract.OrderEvent;
import com.s2.saga.common.contract.PaymentEvent;
import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.common.contract.ShippingEvent;
import com.s2.saga.common.test.TestJson;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Every event on the wire must survive a JSON round trip as the right sealed subtype. */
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
    void orderEvents() {
        roundTrips(OrderEvent.OrderCreated.of(orderId, "C-1001", new BigDecimal("450.00"), address), OrderEvent.class, "OrderCreated");
    }

    @Test
    void paymentEvents() {
        roundTrips(PaymentEvent.PaymentProcessed.of(orderId, UUID.randomUUID(), "C-1001", new BigDecimal("450.00"), address),
                PaymentEvent.class, "PaymentProcessed");
        roundTrips(PaymentEvent.PaymentFailed.of(orderId, "no money"), PaymentEvent.class, "PaymentFailed");
        roundTrips(PaymentEvent.PaymentRefunded.of(orderId, UUID.randomUUID()), PaymentEvent.class, "PaymentRefunded");
    }

    @Test
    void shippingEvents() {
        roundTrips(ShippingEvent.ShippingArranged.of(orderId, "TRK-1"), ShippingEvent.class, "ShippingArranged");
        roundTrips(ShippingEvent.ShippingFailed.of(orderId, "bad pincode"), ShippingEvent.class, "ShippingFailed");
    }

    @Test
    void garbageIsNonRetryable() {
        assertThatThrownBy(() -> codec.read("not json", PaymentEvent.class))
                .isInstanceOf(NonRetryableMessageException.class);
        assertThatThrownBy(() -> codec.read("{\"type\":\"Unknown\"}", PaymentEvent.class))
                .isInstanceOf(NonRetryableMessageException.class);
    }
}
