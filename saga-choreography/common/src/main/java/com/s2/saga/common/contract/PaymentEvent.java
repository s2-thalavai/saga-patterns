package com.s2.saga.common.contract;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.math.BigDecimal;
import java.util.UUID;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = PaymentEvent.PaymentProcessed.class, name = "PaymentProcessed"),
        @JsonSubTypes.Type(value = PaymentEvent.PaymentFailed.class, name = "PaymentFailed"),
        @JsonSubTypes.Type(value = PaymentEvent.PaymentRefunded.class, name = "PaymentRefunded")
})
public sealed interface PaymentEvent extends SagaMessage {

    /**
     * Event-carried state transfer: Shipping needs the address, so Payment has to forward it.
     * This is the "risk of tight coupling" from the diagram - Payment's contract now depends on
     * what Shipping needs.
     */
    record PaymentProcessed(UUID messageId, UUID orderId, UUID paymentId, String customerId,
                            BigDecimal amount, ShippingAddress shippingAddress) implements PaymentEvent {
        public static PaymentProcessed of(UUID orderId, UUID paymentId, String customerId,
                                          BigDecimal amount, ShippingAddress address) {
            return new PaymentProcessed(UUID.randomUUID(), orderId, paymentId, customerId, amount, address);
        }
    }

    record PaymentFailed(UUID messageId, UUID orderId, String reason) implements PaymentEvent {
        public static PaymentFailed of(UUID orderId, String reason) {
            return new PaymentFailed(UUID.randomUUID(), orderId, reason);
        }
    }

    record PaymentRefunded(UUID messageId, UUID orderId, UUID paymentId) implements PaymentEvent {
        public static PaymentRefunded of(UUID orderId, UUID paymentId) {
            return new PaymentRefunded(UUID.randomUUID(), orderId, paymentId);
        }
    }
}
