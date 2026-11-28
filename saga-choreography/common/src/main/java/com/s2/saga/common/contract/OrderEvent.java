package com.s2.saga.common.contract;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.math.BigDecimal;
import java.util.UUID;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes(@JsonSubTypes.Type(value = OrderEvent.OrderCreated.class, name = "OrderCreated"))
public sealed interface OrderEvent extends SagaMessage {

    record OrderCreated(UUID messageId, UUID orderId, String customerId,
                        BigDecimal totalAmount, ShippingAddress shippingAddress) implements OrderEvent {
        public static OrderCreated of(UUID orderId, String customerId, BigDecimal totalAmount, ShippingAddress address) {
            return new OrderCreated(UUID.randomUUID(), orderId, customerId, totalAmount, address);
        }
    }
}
