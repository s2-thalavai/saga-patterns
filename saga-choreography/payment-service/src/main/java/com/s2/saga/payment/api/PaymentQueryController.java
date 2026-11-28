package com.s2.saga.payment.api;

import com.s2.saga.payment.domain.CustomerWalletRepository;
import com.s2.saga.payment.domain.PaymentRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Read-only endpoints to observe balances and refunds while testing the saga. */
@RestController
@RequestMapping("/api")
public class PaymentQueryController {

    public record WalletView(String customerId, BigDecimal balance) {
    }

    public record PaymentView(UUID id, UUID orderId, String customerId, BigDecimal amount,
                              String status, String failureReason, Instant updatedAt) {
    }

    private final CustomerWalletRepository wallets;
    private final PaymentRepository payments;

    public PaymentQueryController(CustomerWalletRepository wallets, PaymentRepository payments) {
        this.wallets = wallets;
        this.payments = payments;
    }

    @GetMapping("/wallets/{customerId}")
    public ResponseEntity<WalletView> wallet(@PathVariable String customerId) {
        return ResponseEntity.of(wallets.findById(customerId).map(w -> new WalletView(w.getCustomerId(), w.getBalance())));
    }

    @GetMapping("/payments/order/{orderId}")
    public ResponseEntity<PaymentView> paymentForOrder(@PathVariable UUID orderId) {
        return ResponseEntity.of(payments.findByOrderId(orderId).map(p -> new PaymentView(
                p.getId(), p.getOrderId(), p.getCustomerId(), p.getAmount(),
                p.getStatus().name(), p.getFailureReason(), p.getUpdatedAt())));
    }
}
