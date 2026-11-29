package com.s2.saga.order.app;

import com.s2.saga.common.contract.OrderEvent;
import com.s2.saga.common.contract.SagaMessage;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.OutboxPublisher;
import com.s2.saga.order.api.CreateOrderRequest;
import com.s2.saga.order.api.OrderNotFoundException;
import com.s2.saga.order.api.OrderResponse;
import com.s2.saga.order.domain.Order;
import com.s2.saga.order.domain.OrderRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderServiceTest {

    private final OrderRepository orders = mock(OrderRepository.class);
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final OrderService service = new OrderService(orders, outbox);

    static CreateOrderRequest request() {
        return new CreateOrderRequest("C-1001",
                List.of(new CreateOrderRequest.Item("SKU-1", 2, new BigDecimal("100.00"))),
                new CreateOrderRequest.Address("12 MG Road", "Bengaluru", "560001"));
    }

    @Test
    void placeOrderSavesPendingOrderAndStagesOrderCreated() {
        when(orders.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse response = service.placeOrder(request());

        assertThat(response.status()).isEqualTo("PENDING");
        assertThat(response.totalAmount()).isEqualByComparingTo("200.00");
        ArgumentCaptor<SagaMessage> event = ArgumentCaptor.forClass(SagaMessage.class);
        verify(outbox).publish(eq(Topics.ORDER_EVENTS), event.capture());
        assertThat(event.getValue()).isInstanceOfSatisfying(OrderEvent.OrderCreated.class, e -> {
            assertThat(e.orderId()).isEqualTo(response.id());
            assertThat(e.customerId()).isEqualTo("C-1001");
            assertThat(e.totalAmount()).isEqualByComparingTo("200.00");
            assertThat(e.shippingAddress().pincode()).isEqualTo("560001");
        });
    }

    @Test
    void unknownOrderIsNotFound() {
        UUID id = UUID.randomUUID();
        when(orders.findWithItemsById(id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.findOrder(id)).isInstanceOf(OrderNotFoundException.class);
    }
}
