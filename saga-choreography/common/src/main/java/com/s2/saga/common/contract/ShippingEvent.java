package com.s2.saga.common.contract;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.util.UUID;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = ShippingEvent.ShippingArranged.class, name = "ShippingArranged"),
        @JsonSubTypes.Type(value = ShippingEvent.ShippingFailed.class, name = "ShippingFailed")
})
public sealed interface ShippingEvent extends SagaMessage {

    record ShippingArranged(UUID messageId, UUID orderId, String trackingNumber) implements ShippingEvent {
        public static ShippingArranged of(UUID orderId, String trackingNumber) {
            return new ShippingArranged(UUID.randomUUID(), orderId, trackingNumber);
        }
    }

    record ShippingFailed(UUID messageId, UUID orderId, String reason) implements ShippingEvent {
        public static ShippingFailed of(UUID orderId, String reason) {
            return new ShippingFailed(UUID.randomUUID(), orderId, reason);
        }
    }
}
