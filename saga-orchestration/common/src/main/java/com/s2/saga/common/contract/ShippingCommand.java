package com.s2.saga.common.contract;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.util.UUID;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes(@JsonSubTypes.Type(value = ShippingCommand.InitiateShipping.class, name = "InitiateShipping"))
public sealed interface ShippingCommand extends SagaMessage {

    record InitiateShipping(UUID messageId, UUID orderId, String customerId,
                            ShippingAddress shippingAddress) implements ShippingCommand {
        public static InitiateShipping of(UUID orderId, String customerId, ShippingAddress address) {
            return new InitiateShipping(UUID.randomUUID(), orderId, customerId, address);
        }
    }
}
