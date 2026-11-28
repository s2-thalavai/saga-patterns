package com.s2.saga.orchestrator.domain;

/**
 * <pre>
 * PAYMENT_PENDING --PaymentCompleted--> SHIPPING_PENDING --OrderShipped--> COMPLETED
 *       |                                     |
 *  PaymentFailed                        ShippingFailed
 *       v                                     v
 *     FAILED                           COMPENSATING --PaymentRefunded--> COMPENSATED
 * </pre>
 */
public enum SagaState {
    PAYMENT_PENDING,
    SHIPPING_PENDING,
    COMPLETED,
    COMPENSATING,
    COMPENSATED,
    FAILED;

    public boolean isTerminal() {
        return this == COMPLETED || this == COMPENSATED || this == FAILED;
    }
}
