package com.s2.saga.order.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "orders")
public class Order {

    public record Line(String sku, int quantity, BigDecimal unitPrice) {
    }

    @Id
    private UUID id;

    @Column(name = "customer_id", nullable = false, length = 50)
    private String customerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OrderStatus status;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Embedded
    private Address shippingAddress;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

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

    protected Order() {
    }

    public static Order place(String customerId, Address shippingAddress, List<Line> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("An order needs at least one line");
        }
        Order order = new Order();
        order.id = UUID.randomUUID();
        order.customerId = customerId;
        order.shippingAddress = shippingAddress;
        order.status = OrderStatus.PENDING;
        lines.forEach(l -> order.items.add(new OrderItem(order, l.sku(), l.quantity(), l.unitPrice())));
        order.totalAmount = order.items.stream().map(OrderItem::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        order.createdAt = Instant.now();
        order.updatedAt = order.createdAt;
        return order;
    }

    /**
     * In choreography, payment.events and shipping.events are different topics, so the Order Service
     * may see ShippingArranged BEFORE PaymentProcessed. A late PaymentProcessed is therefore a no-op.
     */
    public void confirmPayment() {
        if (status == OrderStatus.PENDING) {
            this.status = OrderStatus.PAYMENT_CONFIRMED;
            touch();
        }
    }

    public void complete(String trackingNumber) {
        if (status == OrderStatus.COMPLETED) {
            return;
        }
        if (status == OrderStatus.CANCELLED) {
            throw new IllegalStateException("Order " + id + " is already cancelled");
        }
        this.status = OrderStatus.COMPLETED;
        this.trackingNumber = trackingNumber;
        touch();
    }

    public void cancel(String reason) {
        if (status == OrderStatus.CANCELLED) {
            return;
        }
        if (status == OrderStatus.COMPLETED) {
            throw new IllegalStateException("Order " + id + " is already completed");
        }
        this.status = OrderStatus.CANCELLED;
        this.failureReason = truncate(reason);
        touch();
    }

    private void touch() {
        this.updatedAt = Instant.now();
    }

    private static String truncate(String s) {
        return s == null || s.length() <= 500 ? s : s.substring(0, 500);
    }

    public UUID getId() { return id; }
    public String getCustomerId() { return customerId; }
    public OrderStatus getStatus() { return status; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public Address getShippingAddress() { return shippingAddress; }
    public List<OrderItem> getItems() { return List.copyOf(items); }
    public String getTrackingNumber() { return trackingNumber; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
