package com.s2.saga.shipping;

import com.s2.saga.common.contract.PaymentEvent;
import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.test.AbstractIntegrationTest;
import com.s2.saga.common.test.KafkaTestClient;
import com.s2.saga.shipping.domain.ShipmentRepository;
import com.s2.saga.shipping.domain.ShipmentStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ShippingServiceIT extends AbstractIntegrationTest {

    @Autowired JsonCodec codec;
    @Autowired ShipmentRepository shipments;

    private final KafkaTestClient kafka = kafka();

    private void paymentProcessed(UUID orderId, String pincode) {
        var event = PaymentEvent.PaymentProcessed.of(orderId, UUID.randomUUID(), "C-1001", BigDecimal.TEN,
                new ShippingAddress("12 MG Road", "Bengaluru", pincode));
        kafka.send(Topics.PAYMENT_EVENTS, orderId, codec.write(event));
    }

    @Test
    void paymentProcessedArrangesShipment() {
        UUID orderId = UUID.randomUUID();
        paymentProcessed(orderId, "560001");

        kafka.awaitMessage(Topics.SHIPPING_EVENTS, orderId, "ShippingArranged", TIMEOUT);
        assertThat(shipments.findByOrderId(orderId).orElseThrow().getStatus()).isEqualTo(ShipmentStatus.ARRANGED);
    }

    @Test
    void unserviceablePincodePublishesShippingFailed() {
        UUID orderId = UUID.randomUUID();
        paymentProcessed(orderId, "000000");

        kafka.awaitMessage(Topics.SHIPPING_EVENTS, orderId, "ShippingFailed", TIMEOUT);
        assertThat(shipments.findByOrderId(orderId).orElseThrow().getStatus()).isEqualTo(ShipmentStatus.FAILED);
    }

    @Test
    void paymentFailedIsIgnored() {
        UUID orderId = UUID.randomUUID();
        kafka.send(Topics.PAYMENT_EVENTS, orderId, codec.write(PaymentEvent.PaymentFailed.of(orderId, "no money")));

        await().pollDelay(Duration.ofSeconds(3)).atMost(TIMEOUT).untilAsserted(() ->
                assertThat(shipments.findByOrderId(orderId)).isEmpty());
        assertThat(kafka.allMessages(Topics.SHIPPING_EVENTS, orderId, "ShippingArranged", Duration.ofSeconds(1))).isEmpty();
    }
}
