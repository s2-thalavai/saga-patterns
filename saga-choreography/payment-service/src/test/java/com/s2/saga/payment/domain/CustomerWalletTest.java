package com.s2.saga.payment.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CustomerWalletTest {

    @Test
    void debitAndCredit() {
        CustomerWallet wallet = new CustomerWallet("C-1", new BigDecimal("100.00"));
        wallet.debit(new BigDecimal("40.00"));
        assertThat(wallet.getBalance()).isEqualByComparingTo("60.00");
        wallet.credit(new BigDecimal("40.00"));
        assertThat(wallet.getBalance()).isEqualByComparingTo("100.00");
    }

    @Test
    void canSpendExactBalanceButNotMore() {
        CustomerWallet wallet = new CustomerWallet("C-1", new BigDecimal("100.00"));
        assertThat(wallet.canAfford(new BigDecimal("100.00"))).isTrue();
        assertThat(wallet.canAfford(new BigDecimal("100.01"))).isFalse();
        assertThatThrownBy(() -> wallet.debit(new BigDecimal("100.01"))).isInstanceOf(IllegalStateException.class);
        assertThat(wallet.getBalance()).isEqualByComparingTo("100.00");
    }
}
