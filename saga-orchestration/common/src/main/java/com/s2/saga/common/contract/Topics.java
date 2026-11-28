package com.s2.saga.common.contract;

import java.util.List;

/** Orchestration: services talk only to the orchestrator via command / reply channels. */
public final class Topics {

    /** Order Service -> Orchestrator: "trigger the saga" (step 2 in the diagram). */
    public static final String ORDER_EVENTS = "order.events";
    /** Orchestrator -> Order Service: final status update (step 7). */
    public static final String ORDER_COMMANDS = "order.commands";
    /** Orchestrator -> Payment Service (step 3). */
    public static final String PAYMENT_COMMANDS = "payment.commands";
    /** Payment Service -> Orchestrator (step 4). */
    public static final String PAYMENT_REPLIES = "payment.replies";
    /** Orchestrator -> Shipping Service (step 5). */
    public static final String SHIPPING_COMMANDS = "shipping.commands";
    /** Shipping Service -> Orchestrator (step 6). */
    public static final String SHIPPING_REPLIES = "shipping.replies";

    public static final List<String> ALL = List.of(
            ORDER_EVENTS, ORDER_COMMANDS, PAYMENT_COMMANDS, PAYMENT_REPLIES, SHIPPING_COMMANDS, SHIPPING_REPLIES);

    private Topics() {
    }
}
