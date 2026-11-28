package com.s2.saga.common.contract;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.util.UUID;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = PaymentReply.PaymentCompleted.class, name = "PaymentCompleted"),
        @JsonSubTypes.Type(value = PaymentReply.PaymentFailed.class, name = "PaymentFailed"),
        @JsonSubTypes.Type(value = PaymentReply.PaymentRefunded.class, name = "PaymentRefunded")
})
public sealed interface PaymentReply extends SagaMessage {

    record PaymentCompleted(UUID messageId, UUID orderId, UUID paymentId) implements PaymentReply {
        public static PaymentCompleted of(UUID orderId, UUID paymentId) {
            return new PaymentCompleted(UUID.randomUUID(), orderId, paymentId);
        }
    }

    record PaymentFailed(UUID messageId, UUID orderId, String reason) implements PaymentReply {
        public static PaymentFailed of(UUID orderId, String reason) {
            return new PaymentFailed(UUID.randomUUID(), orderId, reason);
        }
    }

    record PaymentRefunded(UUID messageId, UUID orderId, UUID paymentId) implements PaymentReply {
        public static PaymentRefunded of(UUID orderId, UUID paymentId) {
            return new PaymentRefunded(UUID.randomUUID(), orderId, paymentId);
        }
    }
}
