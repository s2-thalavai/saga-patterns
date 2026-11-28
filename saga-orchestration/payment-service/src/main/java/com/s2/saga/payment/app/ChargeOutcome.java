package com.s2.saga.payment.app;

import java.util.UUID;

public sealed interface ChargeOutcome {
    record Charged(UUID paymentId) implements ChargeOutcome {
    }

    record Declined(String reason) implements ChargeOutcome {
    }
}
