package com.s2.saga.common.contract;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.util.UUID;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = OrderCommand.CompleteOrder.class, name = "CompleteOrder"),
        @JsonSubTypes.Type(value = OrderCommand.CancelOrder.class, name = "CancelOrder")
})
public sealed interface OrderCommand extends SagaMessage {

    record CompleteOrder(UUID messageId, UUID orderId, String trackingNumber) implements OrderCommand {
        public static CompleteOrder of(UUID orderId, String trackingNumber) {
            return new CompleteOrder(UUID.randomUUID(), orderId, trackingNumber);
        }
    }

    record CancelOrder(UUID messageId, UUID orderId, String reason) implements OrderCommand {
        public static CancelOrder of(UUID orderId, String reason) {
            return new CancelOrder(UUID.randomUUID(), orderId, reason);
        }
    }
}
