package com.s2.saga.orchestrator.domain;

import com.s2.saga.common.contract.ShippingAddress;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Persistent saga state machine. The orchestrator is stateful: it survives restarts because
 * every transition is committed together with the next command (via the outbox).
 */
@Entity
@Table(name = "saga_instance")
public class SagaInstance {

    @Id
    private UUID id;

    @Column(name = "order_id", nullable = false, unique = true)
    private UUID orderId;

    @Column(name = "customer_id", nullable = false, length = 50)
    private String customerId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Embedded
    private SagaAddress shippingAddress;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private SagaState state;

    @Column(name = "payment_id")
    private UUID paymentId;

    @Column(name = "tracking_number", length = 50)
    private String trackingNumber;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    protected SagaInstance() {
    }

    public static SagaInstance start(UUID orderId, String customerId, BigDecimal amount, ShippingAddress address) {
        SagaInstance saga = new SagaInstance();
        saga.id = UUID.randomUUID();
        saga.orderId = orderId;
        saga.customerId = customerId;
        saga.amount = amount;
        saga.shippingAddress = SagaAddress.from(address);
        saga.state = SagaState.PAYMENT_PENDING;
        saga.createdAt = Instant.now();
        saga.updatedAt = saga.createdAt;
        return saga;
    }

    public void paymentCompleted(UUID paymentId) {
        expect(SagaState.PAYMENT_PENDING);
        this.paymentId = paymentId;
        moveTo(SagaState.SHIPPING_PENDING);
    }

    public void paymentFailed(String reason) {
        expect(SagaState.PAYMENT_PENDING);
        this.failureReason = truncate(reason);
        moveTo(SagaState.FAILED);
    }

    public void shipped(String trackingNumber) {
        expect(SagaState.SHIPPING_PENDING);
        this.trackingNumber = trackingNumber;
        moveTo(SagaState.COMPLETED);
    }

    public void shippingFailed(String reason) {
        expect(SagaState.SHIPPING_PENDING);
        this.failureReason = truncate(reason);
        moveTo(SagaState.COMPENSATING);
    }

    public void paymentRefunded() {
        expect(SagaState.COMPENSATING);
        moveTo(SagaState.COMPENSATED);
    }

    private void expect(SagaState expected) {
        if (state != expected) {
            throw new IllegalStateException(
                    "Saga for order " + orderId + " expected " + expected + " but was " + state);
        }
    }

    private void moveTo(SagaState next) {
        this.state = next;
        this.updatedAt = Instant.now();
    }

    private static String truncate(String s) {
        return s == null || s.length() <= 500 ? s : s.substring(0, 500);
    }

    public UUID getId() { return id; }
    public UUID getOrderId() { return orderId; }
    public String getCustomerId() { return customerId; }
    public BigDecimal getAmount() { return amount; }
    public ShippingAddress getShippingAddress() { return shippingAddress.toContract(); }
    public SagaState getState() { return state; }
    public UUID getPaymentId() { return paymentId; }
    public String getTrackingNumber() { return trackingNumber; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
