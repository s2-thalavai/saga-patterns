package com.s2.saga.payment.app;

import com.s2.saga.payment.domain.CustomerWallet;
import com.s2.saga.payment.domain.CustomerWalletRepository;
import com.s2.saga.payment.domain.Payment;
import com.s2.saga.payment.domain.PaymentRepository;
import com.s2.saga.payment.domain.PaymentStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Pure local business logic. Knows nothing about sagas, Kafka or which pattern is used. */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository payments;
    private final CustomerWalletRepository wallets;

    public PaymentService(PaymentRepository payments, CustomerWalletRepository wallets) {
        this.payments = payments;
        this.wallets = wallets;
    }

    @Transactional
    public ChargeOutcome charge(UUID orderId, String customerId, BigDecimal amount) {
        // Business-level idempotency: one payment per order, whatever the messageId.
        Optional<Payment> existing = payments.findByOrderId(orderId);
        if (existing.isPresent()) {
            Payment p = existing.get();
            return p.getStatus() == PaymentStatus.FAILED
                    ? new ChargeOutcome.Declined(p.getFailureReason())
                    : new ChargeOutcome.Charged(p.getId());
        }

        Optional<CustomerWallet> wallet = wallets.findById(customerId);
        if (wallet.isEmpty()) {
            return decline(orderId, customerId, amount, "Unknown customer " + customerId);
        }
        if (!wallet.get().canAfford(amount)) {
            return decline(orderId, customerId, amount,
                    "Insufficient balance: required " + amount + ", available " + wallet.get().getBalance());
        }

        wallet.get().debit(amount);
        Payment payment = payments.save(Payment.charged(orderId, customerId, amount));
        log.info("Charged {} to {} for order {} (payment {})", amount, customerId, orderId, payment.getId());
        return new ChargeOutcome.Charged(payment.getId());
    }

    /** Compensation. Returns the refunded payment id, or empty if nothing was charged. */
    @Transactional
    public Optional<UUID> refund(UUID orderId) {
        Optional<Payment> payment = payments.findByOrderId(orderId);
        if (payment.isEmpty() || payment.get().getStatus() != PaymentStatus.CHARGED) {
            log.info("Nothing to refund for order {}", orderId);
            return payment.map(Payment::getId);
        }
        Payment p = payment.get();
        wallets.findById(p.getCustomerId()).ifPresent(w -> w.credit(p.getAmount()));
        p.markRefunded();
        log.info("Refunded {} to {} for order {}", p.getAmount(), p.getCustomerId(), orderId);
        return Optional.of(p.getId());
    }

    private ChargeOutcome decline(UUID orderId, String customerId, BigDecimal amount, String reason) {
        payments.save(Payment.failed(orderId, customerId, amount, reason));
        log.warn("Payment declined for order {}: {}", orderId, reason);
        return new ChargeOutcome.Declined(reason);
    }
}
