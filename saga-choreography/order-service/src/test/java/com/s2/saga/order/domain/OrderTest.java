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
    void computesTotalFromLines() {
        assertThat(newOrder().getTotalAmount()).isEqualByComparingTo("599.50");
    }

    @Test
    void happyPath() {
        Order order = newOrder();
        order.confirmPayment();
        order.complete("TRK-1");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
    }

    @Test
    void latePaymentEventAfterShippingIsIgnored() {
        Order order = newOrder();
        order.complete("TRK-1");     // ShippingArranged overtook PaymentProcessed
        order.confirmPayment();      // late event: no-op
        assertThat(order.getStatus()).isEqualTo(OrderStatus.COMPLETED);
    }

    @Test
    void cancelledOrderCannotComplete() {
        Order order = newOrder();
        order.cancel("Payment failed");
        assertThatThrownBy(() -> order.complete("TRK-1")).isInstanceOf(IllegalStateException.class);
    }
}
