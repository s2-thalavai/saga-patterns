package com.s2.saga.shipping.app;

import com.s2.saga.shipping.domain.Shipment;
import com.s2.saga.shipping.domain.ShipmentRepository;
import com.s2.saga.shipping.domain.ShipmentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShippingServiceTest {

    private final ShipmentRepository shipments = mock(ShipmentRepository.class);
    private final ShippingService service = new ShippingService(shipments, Set.of("000000"));
    private final UUID orderId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(shipments.findByOrderId(any())).thenReturn(Optional.empty());
        when(shipments.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void arrangesShipmentWithTrackingNumber() {
        ShipmentOutcome outcome = service.arrange(orderId, "C-1", "560001");

        assertThat(outcome).isInstanceOf(ShipmentOutcome.Arranged.class);
        assertThat(((ShipmentOutcome.Arranged) outcome).trackingNumber()).matches("TRK-[0-9A-F]{8}");
        ArgumentCaptor<Shipment> saved = ArgumentCaptor.forClass(Shipment.class);
        verify(shipments).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(ShipmentStatus.ARRANGED);
    }

    @Test
    void rejectsUnserviceablePincode() {
        ShipmentOutcome outcome = service.arrange(orderId, "C-1", "000000");

        assertThat(outcome).isEqualTo(new ShipmentOutcome.Rejected("Pincode 000000 is not serviceable"));
        ArgumentCaptor<Shipment> saved = ArgumentCaptor.forClass(Shipment.class);
        verify(shipments).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(ShipmentStatus.FAILED);
    }

    @Test
    void secondRequestForSameOrderReturnsExistingShipment() {
        Shipment existing = Shipment.arranged(orderId, "C-1", "560001");
        when(shipments.findByOrderId(orderId)).thenReturn(Optional.of(existing));

        ShipmentOutcome outcome = service.arrange(orderId, "C-1", "560001");

        assertThat(outcome).isEqualTo(new ShipmentOutcome.Arranged(existing.getTrackingNumber()));
        verify(shipments, never()).save(any());
    }
}
