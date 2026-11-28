package com.s2.saga.common.contract;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.util.UUID;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = ShippingReply.OrderShipped.class, name = "OrderShipped"),
        @JsonSubTypes.Type(value = ShippingReply.ShippingFailed.class, name = "ShippingFailed")
})
public sealed interface ShippingReply extends SagaMessage {

    record OrderShipped(UUID messageId, UUID orderId, String trackingNumber) implements ShippingReply {
        public static OrderShipped of(UUID orderId, String trackingNumber) {
            return new OrderShipped(UUID.randomUUID(), orderId, trackingNumber);
        }
    }

    record ShippingFailed(UUID messageId, UUID orderId, String reason) implements ShippingReply {
        public static ShippingFailed of(UUID orderId, String reason) {
            return new ShippingFailed(UUID.randomUUID(), orderId, reason);
        }
    }
}
