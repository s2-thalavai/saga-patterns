package com.s2.saga.order.api;

import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.order.domain.Order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderResponse(
        UUID id,
        String customerId,
        String status,
        BigDecimal totalAmount,
        List<Item> items,
        ShippingAddress shippingAddress,
        String trackingNumber,
        String failureReason,
        Instant createdAt,
        Instant updatedAt) {

    public record Item(String sku, int quantity, BigDecimal unitPrice) {
    }

    public static OrderResponse from(Order o) {
        return new OrderResponse(
                o.getId(),
                o.getCustomerId(),
                o.getStatus().name(),
                o.getTotalAmount(),
                o.getItems().stream().map(i -> new Item(i.getSku(), i.getQuantity(), i.getUnitPrice())).toList(),
                o.getShippingAddress().toContract(),
                o.getTrackingNumber(),
                o.getFailureReason(),
                o.getCreatedAt(),
                o.getUpdatedAt());
    }
}
