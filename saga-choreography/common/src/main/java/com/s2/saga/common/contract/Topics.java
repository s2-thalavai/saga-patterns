package com.s2.saga.common.contract;

import java.util.List;

/**
 * Choreography: no commands, only domain events. Each service publishes facts about
 * itself on its own topic and subscribes to the topics it cares about.
 */
public final class Topics {

    /** Order Service publishes (step 1). Payment Service subscribes. */
    public static final String ORDER_EVENTS = "order.events";
    /** Payment Service publishes (step 2). Shipping + Order subscribe. */
    public static final String PAYMENT_EVENTS = "payment.events";
    /** Shipping Service publishes (step 4). Order + Payment (for compensation) subscribe. */
    public static final String SHIPPING_EVENTS = "shipping.events";

    public static final List<String> ALL = List.of(ORDER_EVENTS, PAYMENT_EVENTS, SHIPPING_EVENTS);

    private Topics() {
    }
}
