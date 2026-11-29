package com.s2.saga.payment.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentTest {

    @Test
    void chargedPaymentCanBeRefundedOnce() {
        Payment payment = Payment.charged(UUID.randomUUID(), "C-1", new BigDecimal("10.00"));
        payment.markRefunded();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThatThrownBy(payment::markRefunded).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void failedPaymentCannotBeRefunded() {
        Payment payment = Payment.failed(UUID.randomUUID(), "C-1", new BigDecimal("10.00"), "no money");
        assertThat(payment.getFailureReason()).isEqualTo("no money");
        assertThatThrownBy(payment::markRefunded).isInstanceOf(IllegalStateException.class);
    }
}
