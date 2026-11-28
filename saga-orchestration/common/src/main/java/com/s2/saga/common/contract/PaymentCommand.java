package com.s2.saga.common.contract;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.math.BigDecimal;
import java.util.UUID;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = PaymentCommand.ProcessPayment.class, name = "ProcessPayment"),
        @JsonSubTypes.Type(value = PaymentCommand.RefundPayment.class, name = "RefundPayment")
})
public sealed interface PaymentCommand extends SagaMessage {

    record ProcessPayment(UUID messageId, UUID orderId, String customerId, BigDecimal amount) implements PaymentCommand {
        public static ProcessPayment of(UUID orderId, String customerId, BigDecimal amount) {
            return new ProcessPayment(UUID.randomUUID(), orderId, customerId, amount);
        }
    }

    /** Compensating command. */
    record RefundPayment(UUID messageId, UUID orderId, String reason) implements PaymentCommand {
        public static RefundPayment of(UUID orderId, String reason) {
            return new RefundPayment(UUID.randomUUID(), orderId, reason);
        }
    }
}
