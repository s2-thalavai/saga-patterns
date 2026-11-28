package com.s2.saga.common.messaging;

import com.s2.saga.common.contract.SagaMessage;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stages a message in the outbox. MANDATORY propagation guarantees callers do this
 * inside the same transaction as their state change.
 */
@Component
public class OutboxPublisher {

    private final OutboxEventRepository repository;
    private final JsonCodec codec;

    public OutboxPublisher(OutboxEventRepository repository, JsonCodec codec) {
        this.repository = repository;
        this.codec = codec;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(String topic, SagaMessage message) {
        repository.save(new OutboxEvent(
                message.orderId(),
                topic,
                message.getClass().getSimpleName(),
                codec.write(message)));
    }
}
