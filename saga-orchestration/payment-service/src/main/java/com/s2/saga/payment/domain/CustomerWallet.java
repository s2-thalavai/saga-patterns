package com.s2.saga.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;

/** Simulated customer balance. @Version gives optimistic locking against concurrent debits. */
@Entity
@Table(name = "customer_wallet")
public class CustomerWallet {

    @Id
    @Column(name = "customer_id", length = 50)
    private String customerId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal balance;

    @Version
    private Long version;

    protected CustomerWallet() {
    }

    public CustomerWallet(String customerId, BigDecimal balance) {
        this.customerId = customerId;
        this.balance = balance;
    }

    public boolean canAfford(BigDecimal amount) {
        return balance.compareTo(amount) >= 0;
    }

    public void debit(BigDecimal amount) {
        if (!canAfford(amount)) {
            throw new IllegalStateException("Insufficient balance for " + customerId);
        }
        balance = balance.subtract(amount);
    }

    public void credit(BigDecimal amount) {
        balance = balance.add(amount);
    }

    public String getCustomerId() { return customerId; }
    public BigDecimal getBalance() { return balance; }
}
