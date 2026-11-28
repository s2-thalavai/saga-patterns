package com.s2.saga.common.messaging;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Makes consumers idempotent. Because the processed_message insert commits atomically with the
 * business change, a redelivered message (after a crash or rebalance) is detected and skipped.
 */
@Component
public class IdempotencyGuard {

    private final ProcessedMessageRepository repository;

    public IdempotencyGuard(ProcessedMessageRepository repository) {
        this.repository = repository;
    }

    /** @return true if this is the first time the message is seen and it should be processed */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean firstDelivery(UUID messageId) {
        if (repository.existsById(messageId)) {
            return false;
        }
        repository.save(new ProcessedMessage(messageId));
        return true;
    }
}
