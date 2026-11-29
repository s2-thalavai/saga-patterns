package com.s2.saga.common.messaging;

import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutboxRelayTest {

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final OutboxRelay relay = new OutboxRelay(repository, kafka, 100, 168);

    private OutboxEvent pending(String topic) {
        return new OutboxEvent(UUID.randomUUID(), topic, "TestMessage", "{\"type\":\"TestMessage\"}");
    }

    @Test
    void sendsEachPendingEventKeyedByAggregateAndMarksItPublished() {
        OutboxEvent first = pending("a.topic");
        OutboxEvent second = pending("b.topic");
        when(repository.lockNextBatch(100)).thenReturn(List.of(first, second));
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));

        relay.relay();

        verify(kafka).send("a.topic", first.getAggregateId().toString(), first.getPayload());
        verify(kafka).send("b.topic", second.getAggregateId().toString(), second.getPayload());
        assertThat(first.getPublishedAt()).isNotNull();
        assertThat(second.getPublishedAt()).isNotNull();
    }

    @Test
    void failedSendLeavesEventUnpublishedSoItIsRetried() {
        OutboxEvent event = pending("a.topic");
        when(repository.lockNextBatch(100)).thenReturn(List.of(event));
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker down")));

        assertThatThrownBy(relay::relay).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(event.getId().toString());
        assertThat(event.getPublishedAt()).isNull();
    }

    @Test
    void doesNothingWhenOutboxIsEmpty() {
        when(repository.lockNextBatch(100)).thenReturn(List.of());

        relay.relay();

        verify(kafka, never()).send(anyString(), anyString(), anyString());
    }
}
