package com.s2.saga.payment.app;

import com.s2.saga.payment.domain.CustomerWallet;
import com.s2.saga.payment.domain.CustomerWalletRepository;
import com.s2.saga.payment.domain.Payment;
import com.s2.saga.payment.domain.PaymentRepository;
import com.s2.saga.payment.domain.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentServiceTest {

    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final CustomerWalletRepository wallets = mock(CustomerWalletRepository.class);
    private final PaymentService service = new PaymentService(payments, wallets);
    private final UUID orderId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(payments.findByOrderId(any())).thenReturn(Optional.empty());
        when(payments.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void chargesWalletWhenBalanceIsSufficient() {
        CustomerWallet wallet = new CustomerWallet("C-1", new BigDecimal("500.00"));
        when(wallets.findById("C-1")).thenReturn(Optional.of(wallet));

        ChargeOutcome outcome = service.charge(orderId, "C-1", new BigDecimal("200.00"));

        assertThat(outcome).isInstanceOf(ChargeOutcome.Charged.class);
        assertThat(wallet.getBalance()).isEqualByComparingTo("300.00");
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(PaymentStatus.CHARGED);
        assertThat(((ChargeOutcome.Charged) outcome).paymentId()).isEqualTo(saved.getValue().getId());
    }

    @Test
    void declinesWhenBalanceIsInsufficientAndRecordsFailedPayment() {
        CustomerWallet wallet = new CustomerWallet("C-1", new BigDecimal("100.00"));
        when(wallets.findById("C-1")).thenReturn(Optional.of(wallet));

        ChargeOutcome outcome = service.charge(orderId, "C-1", new BigDecimal("200.00"));

        assertThat(outcome).isInstanceOf(ChargeOutcome.Declined.class);
        assertThat(((ChargeOutcome.Declined) outcome).reason()).contains("Insufficient balance");
        assertThat(wallet.getBalance()).isEqualByComparingTo("100.00");
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(PaymentStatus.FAILED);
    }

    @Test
    void declinesUnknownCustomer() {
        when(wallets.findById("nobody")).thenReturn(Optional.empty());

        ChargeOutcome outcome = service.charge(orderId, "nobody", BigDecimal.TEN);

        assertThat(outcome).isEqualTo(new ChargeOutcome.Declined("Unknown customer nobody"));
    }

    @Test
    void secondChargeForSameOrderReturnsFirstResultWithoutDebitingAgain() {
        Payment existing = Payment.charged(orderId, "C-1", new BigDecimal("200.00"));
        when(payments.findByOrderId(orderId)).thenReturn(Optional.of(existing));

        ChargeOutcome outcome = service.charge(orderId, "C-1", new BigDecimal("200.00"));

        assertThat(outcome).isEqualTo(new ChargeOutcome.Charged(existing.getId()));
        verify(wallets, never()).findById(any());
        verify(payments, never()).save(any());
    }

    @Test
    void refundCreditsWalletAndMarksPaymentRefunded() {
        Payment charged = Payment.charged(orderId, "C-1", new BigDecimal("200.00"));
        CustomerWallet wallet = new CustomerWallet("C-1", new BigDecimal("300.00"));
        when(payments.findByOrderId(orderId)).thenReturn(Optional.of(charged));
        when(wallets.findById("C-1")).thenReturn(Optional.of(wallet));

        Optional<UUID> refunded = service.refund(orderId);

        assertThat(refunded).contains(charged.getId());
        assertThat(charged.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(wallet.getBalance()).isEqualByComparingTo("500.00");
    }

    @Test
    void refundIsIdempotent() {
        Payment refundedAlready = Payment.charged(orderId, "C-1", new BigDecimal("200.00"));
        refundedAlready.markRefunded();
        when(payments.findByOrderId(orderId)).thenReturn(Optional.of(refundedAlready));

        assertThat(service.refund(orderId)).contains(refundedAlready.getId());
        verify(wallets, never()).findById(any());
    }

    @Test
    void refundWithNoPaymentIsANoOp() {
        assertThat(service.refund(orderId)).isEmpty();
    }
}
