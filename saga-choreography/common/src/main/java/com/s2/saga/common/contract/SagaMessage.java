package com.s2.saga.common.contract;

import java.util.UUID;

/** Every command/event carries a unique messageId (for idempotency) and the orderId (saga correlation id + Kafka key). */
public interface SagaMessage {
    UUID messageId();
    UUID orderId();
}
