package com.s2.saga.shipping.app;

import com.s2.saga.shipping.domain.Shipment;
import com.s2.saga.shipping.domain.ShipmentRepository;
import com.s2.saga.shipping.domain.ShipmentStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;

@Service
public class ShippingService {

    private static final Logger log = LoggerFactory.getLogger(ShippingService.class);

    private final ShipmentRepository shipments;
    private final Set<String> unserviceablePincodes;

    public ShippingService(ShipmentRepository shipments,
                           @Value("${shipping.unserviceable-pincodes:000000}") Set<String> unserviceablePincodes) {
        this.shipments = shipments;
        this.unserviceablePincodes = unserviceablePincodes;
    }

    @Transactional
    public ShipmentOutcome arrange(UUID orderId, String customerId, String pincode) {
        var existing = shipments.findByOrderId(orderId);
        if (existing.isPresent()) {
            Shipment s = existing.get();
            return s.getStatus() == ShipmentStatus.ARRANGED
                    ? new ShipmentOutcome.Arranged(s.getTrackingNumber())
                    : new ShipmentOutcome.Rejected(s.getFailureReason());
        }

        if (unserviceablePincodes.contains(pincode)) {
            String reason = "Pincode " + pincode + " is not serviceable";
            shipments.save(Shipment.failed(orderId, customerId, pincode, reason));
            log.warn("Shipping rejected for order {}: {}", orderId, reason);
            return new ShipmentOutcome.Rejected(reason);
        }

        Shipment shipment = shipments.save(Shipment.arranged(orderId, customerId, pincode));
        log.info("Shipment arranged for order {} (tracking {})", orderId, shipment.getTrackingNumber());
        return new ShipmentOutcome.Arranged(shipment.getTrackingNumber());
    }
}
