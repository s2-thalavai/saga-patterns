package com.s2.saga.shipping.api;

import com.s2.saga.shipping.domain.ShipmentRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/shipments")
public class ShipmentQueryController {

    public record ShipmentView(UUID id, UUID orderId, String pincode, String status,
                               String trackingNumber, String failureReason) {
    }

    private final ShipmentRepository shipments;

    public ShipmentQueryController(ShipmentRepository shipments) {
        this.shipments = shipments;
    }

    @GetMapping("/order/{orderId}")
    public ResponseEntity<ShipmentView> byOrder(@PathVariable UUID orderId) {
        return ResponseEntity.of(shipments.findByOrderId(orderId).map(s -> new ShipmentView(
                s.getId(), s.getOrderId(), s.getPincode(), s.getStatus().name(),
                s.getTrackingNumber(), s.getFailureReason())));
    }
}
