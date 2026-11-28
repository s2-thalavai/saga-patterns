package com.s2.saga.shipping.app;

public sealed interface ShipmentOutcome {
    record Arranged(String trackingNumber) implements ShipmentOutcome {
    }

    record Rejected(String reason) implements ShipmentOutcome {
    }
}
