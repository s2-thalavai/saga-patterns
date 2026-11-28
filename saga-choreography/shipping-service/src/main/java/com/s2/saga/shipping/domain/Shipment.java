package com.s2.saga.shipping.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "shipment")
public class Shipment {

    @Id
    private UUID id;

    @Column(name = "order_id", nullable = false, unique = true)
    private UUID orderId;

    @Column(name = "customer_id", nullable = false, length = 50)
    private String customerId;

    @Column(nullable = false, length = 10)
    private String pincode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ShipmentStatus status;

    @Column(name = "tracking_number", length = 50)
    private String trackingNumber;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Version
    private Long version;

    protected Shipment() {
    }

    private Shipment(UUID orderId, String customerId, String pincode, ShipmentStatus status,
                     String trackingNumber, String failureReason) {
        this.id = UUID.randomUUID();
        this.orderId = orderId;
        this.customerId = customerId;
        this.pincode = pincode;
        this.status = status;
        this.trackingNumber = trackingNumber;
        this.failureReason = failureReason;
        this.createdAt = Instant.now();
    }

    public static Shipment arranged(UUID orderId, String customerId, String pincode) {
        String tracking = "TRK-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return new Shipment(orderId, customerId, pincode, ShipmentStatus.ARRANGED, tracking, null);
    }

    public static Shipment failed(UUID orderId, String customerId, String pincode, String reason) {
        return new Shipment(orderId, customerId, pincode, ShipmentStatus.FAILED, null, reason);
    }

    public UUID getId() { return id; }
    public UUID getOrderId() { return orderId; }
    public String getCustomerId() { return customerId; }
    public String getPincode() { return pincode; }
    public ShipmentStatus getStatus() { return status; }
    public String getTrackingNumber() { return trackingNumber; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
}
