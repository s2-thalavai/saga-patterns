package com.s2.saga.orchestrator.domain;

import com.s2.saga.common.contract.ShippingAddress;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SagaInstanceTest {

    private final SagaInstance saga = SagaInstance.start(
            UUID.randomUUID(), "C-1001", new BigDecimal("999.00"),
            new ShippingAddress("12 MG Road", "Bengaluru", "560001"));

    @Test
    void happyPath() {
        saga.paymentCompleted(UUID.randomUUID());
        assertThat(saga.getState()).isEqualTo(SagaState.SHIPPING_PENDING);

        saga.shipped("TRK-1");
        assertThat(saga.getState()).isEqualTo(SagaState.COMPLETED);
        assertThat(saga.getState().isTerminal()).isTrue();
    }

    @Test
    void paymentFailureEndsSagaWithoutCompensation() {
        saga.paymentFailed("Insufficient balance");
        assertThat(saga.getState()).isEqualTo(SagaState.FAILED);
        assertThat(saga.getFailureReason()).isEqualTo("Insufficient balance");
    }

    @Test
    void shippingFailureTriggersCompensation() {
        saga.paymentCompleted(UUID.randomUUID());
        saga.shippingFailed("Pincode not serviceable");
        assertThat(saga.getState()).isEqualTo(SagaState.COMPENSATING);

        saga.paymentRefunded();
        assertThat(saga.getState()).isEqualTo(SagaState.COMPENSATED);
    }

    @Test
    void rejectsOutOfOrderTransitions() {
        assertThatThrownBy(() -> saga.shipped("TRK-1")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(saga::paymentRefunded).isInstanceOf(IllegalStateException.class);
    }
}
