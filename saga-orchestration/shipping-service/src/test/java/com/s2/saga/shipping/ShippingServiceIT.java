package com.s2.saga.shipping;

import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.common.contract.ShippingCommand;
import com.s2.saga.common.contract.ShippingReply;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.test.AbstractIntegrationTest;
import com.s2.saga.common.test.KafkaTestClient;
import com.s2.saga.shipping.domain.ShipmentRepository;
import com.s2.saga.shipping.domain.ShipmentStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ShippingServiceIT extends AbstractIntegrationTest {

    @Autowired JsonCodec codec;
    @Autowired ShipmentRepository shipments;

    private final KafkaTestClient kafka = kafka();

    private ShippingCommand.InitiateShipping initiate(UUID orderId, String pincode) {
        var command = ShippingCommand.InitiateShipping.of(orderId, "C-1001", new ShippingAddress("12 MG Road", "Bengaluru", pincode));
        kafka.send(Topics.SHIPPING_COMMANDS, orderId, codec.write(command));
        return command;
    }

    @Test
    void serviceablePincodeIsShipped() {
        UUID orderId = UUID.randomUUID();
        initiate(orderId, "560001");

        var reply = codec.read(kafka.awaitMessage(Topics.SHIPPING_REPLIES, orderId, "OrderShipped", TIMEOUT), ShippingReply.class);

        String tracking = ((ShippingReply.OrderShipped) reply).trackingNumber();
        assertThat(tracking).startsWith("TRK-");
        var shipment = shipments.findByOrderId(orderId).orElseThrow();
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.ARRANGED);
        assertThat(shipment.getTrackingNumber()).isEqualTo(tracking);
    }

    @Test
    void unserviceablePincodeFails() {
        UUID orderId = UUID.randomUUID();
        initiate(orderId, "000000");

        kafka.awaitMessage(Topics.SHIPPING_REPLIES, orderId, "ShippingFailed", TIMEOUT);
        assertThat(shipments.findByOrderId(orderId).orElseThrow().getStatus()).isEqualTo(ShipmentStatus.FAILED);
    }

    @Test
    void redeliveredCommandCreatesOneShipment() {
        UUID orderId = UUID.randomUUID();
        var command = initiate(orderId, "560001");
        kafka.send(Topics.SHIPPING_COMMANDS, orderId, codec.write(command));

        kafka.awaitMessage(Topics.SHIPPING_REPLIES, orderId, "OrderShipped", TIMEOUT);
        assertThat(kafka.allMessages(Topics.SHIPPING_REPLIES, orderId, "OrderShipped", Duration.ofSeconds(5))).hasSize(1);
    }
}
