package com.s2.saga.order.app;

import com.s2.saga.common.contract.OrderEvent;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.OutboxPublisher;
import com.s2.saga.order.api.CreateOrderRequest;
import com.s2.saga.order.api.OrderNotFoundException;
import com.s2.saga.order.api.OrderResponse;
import com.s2.saga.order.domain.Address;
import com.s2.saga.order.domain.Order;
import com.s2.saga.order.domain.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orders;
    private final OutboxPublisher outbox;

    public OrderService(OrderRepository orders, OutboxPublisher outbox) {
        this.orders = orders;
        this.outbox = outbox;
    }

    /** Step 1: create the order and publish OrderCreated in ONE local transaction via the outbox. */
    @Transactional
    public OrderResponse placeOrder(CreateOrderRequest request) {
        var a = request.shippingAddress();
        Order order = Order.place(
                request.customerId(),
                new Address(a.line1(), a.city(), a.pincode()),
                request.items().stream().map(i -> new Order.Line(i.sku(), i.quantity(), i.unitPrice())).toList());
        orders.save(order);

        outbox.publish(Topics.ORDER_EVENTS, OrderEvent.OrderCreated.of(
                order.getId(), order.getCustomerId(), order.getTotalAmount(), order.getShippingAddress().toContract()));

        log.info("Order {} placed for customer {} (total {})", order.getId(), order.getCustomerId(), order.getTotalAmount());
        return OrderResponse.from(order);
    }

    @Transactional(readOnly = true)
    public OrderResponse findOrder(UUID id) {
        return orders.findWithItemsById(id).map(OrderResponse::from).orElseThrow(() -> new OrderNotFoundException(id));
    }

    @Transactional
    public void confirmPayment(UUID orderId) {
        load(orderId).confirmPayment();
        log.info("Order {} payment confirmed", orderId);
    }

    @Transactional
    public void completeOrder(UUID orderId, String trackingNumber) {
        load(orderId).complete(trackingNumber);
        log.info("Order {} COMPLETED (tracking {})", orderId, trackingNumber);
    }

    @Transactional
    public void cancelOrder(UUID orderId, String reason) {
        load(orderId).cancel(reason);
        log.info("Order {} CANCELLED: {}", orderId, reason);
    }

    private Order load(UUID orderId) {
        return orders.findById(orderId).orElseThrow(() -> new OrderNotFoundException(orderId));
    }
}
