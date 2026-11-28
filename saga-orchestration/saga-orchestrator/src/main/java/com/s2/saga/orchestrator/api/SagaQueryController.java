package com.s2.saga.orchestrator.api;

import com.s2.saga.orchestrator.domain.SagaInstanceRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A big plus of orchestration: one place to ask "where is this order's saga right now?" */
@RestController
@RequestMapping("/api/sagas")
public class SagaQueryController {

    public record SagaView(UUID sagaId, UUID orderId, String customerId, BigDecimal amount, String state,
                           UUID paymentId, String trackingNumber, String failureReason,
                           Instant createdAt, Instant updatedAt) {
    }

    private final SagaInstanceRepository sagas;

    public SagaQueryController(SagaInstanceRepository sagas) {
        this.sagas = sagas;
    }

    @GetMapping("/order/{orderId}")
    public ResponseEntity<SagaView> byOrder(@PathVariable UUID orderId) {
        return ResponseEntity.of(sagas.findByOrderId(orderId).map(s -> new SagaView(
                s.getId(), s.getOrderId(), s.getCustomerId(), s.getAmount(), s.getState().name(),
                s.getPaymentId(), s.getTrackingNumber(), s.getFailureReason(), s.getCreatedAt(), s.getUpdatedAt())));
    }
}
