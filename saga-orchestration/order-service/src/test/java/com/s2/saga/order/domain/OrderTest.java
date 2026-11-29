package com.s2.saga.order.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderTest {

    private Order newOrder() {
        return Order.place("C-1001", new Address("12 MG Road", "Bengaluru", "560001"),
                List.of(new Order.Line("SKU-1", 2, new BigDecimal("250.00")),
                        new Order.Line("SKU-2", 1, new BigDecimal("99.50"))));
    }

    @Test
    void newOrderIsPendingWithComputedTotal() {
        Order order = newOrder();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(order.getTotalAmount()).isEqualByComparingTo("599.50");
        assertThat(order.getItems()).hasSize(2);
    }

    @Test
    void needsAtLeastOneLine() {
        assertThatThrownBy(() -> Order.place("C-1", new Address("a", "b", "560001"), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void completeIsIdempotent() {
        Order order = newOrder();
        order.complete("TRK-1");
        order.complete("TRK-1");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(order.getTrackingNumber()).isEqualTo("TRK-1");
    }

    @Test
    void cancelIsIdempotentAndKeepsReason() {
        Order order = newOrder();
        order.cancel("Payment failed");
        order.cancel("again");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getFailureReason()).isEqualTo("Payment failed");
    }

    @Test
    void terminalStatesCannotFlip() {
        Order cancelled = newOrder();
        cancelled.cancel("x");
        assertThatThrownBy(() -> cancelled.complete("TRK-1")).isInstanceOf(IllegalStateException.class);

        Order completed = newOrder();
        completed.complete("TRK-1");
        assertThatThrownBy(() -> completed.cancel("x")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void longFailureReasonIsTruncatedToColumnSize() {
        Order order = newOrder();
        order.cancel("x".repeat(800));
        assertThat(order.getFailureReason()).hasSize(500);
    }
}
