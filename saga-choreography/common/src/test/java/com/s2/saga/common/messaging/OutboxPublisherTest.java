package com.s2.saga.common.messaging;

import com.s2.saga.common.contract.OrderEvent;
import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.common.test.TestJson;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class OutboxPublisherTest {

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final OutboxPublisher publisher = new OutboxPublisher(repository, TestJson.codec());

    @Test
    void stagesMessageWithOrderIdAsKeyAndTypeInPayload() {
        UUID orderId = UUID.randomUUID();
        var event = OrderEvent.OrderCreated.of(orderId, "C-1001", new BigDecimal("99.00"),
                new ShippingAddress("12 MG Road", "Bengaluru", "560001"));

        publisher.publish("order.events", event);

        ArgumentCaptor<OutboxEvent> saved = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(repository).save(saved.capture());
        OutboxEvent row = saved.getValue();
        assertThat(row.getTopic()).isEqualTo("order.events");
        assertThat(row.getAggregateId()).isEqualTo(orderId);
        assertThat(row.getMessageKey()).isEqualTo(orderId.toString());
        assertThat(row.getMessageType()).isEqualTo("OrderCreated");
        assertThat(row.getPayload()).contains("\"type\":\"OrderCreated\"").contains(orderId.toString());
        assertThat(row.getPublishedAt()).isNull();
    }
}
