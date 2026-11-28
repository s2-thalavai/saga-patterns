package com.s2.saga.payment.messaging;

import com.s2.saga.common.contract.PaymentCommand;
import com.s2.saga.common.contract.PaymentReply;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.IdempotencyGuard;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.messaging.OutboxPublisher;
import com.s2.saga.payment.app.ChargeOutcome;
import com.s2.saga.payment.app.PaymentService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Step 3 -> 4: receive a command from the orchestrator, do local work, reply. */
@Component
public class PaymentCommandListener {

    private final JsonCodec codec;
    private final IdempotencyGuard idempotency;
    private final PaymentService paymentService;
    private final OutboxPublisher outbox;

    public PaymentCommandListener(JsonCodec codec, IdempotencyGuard idempotency,
                                  PaymentService paymentService, OutboxPublisher outbox) {
        this.codec = codec;
        this.idempotency = idempotency;
        this.paymentService = paymentService;
        this.outbox = outbox;
    }

    @KafkaListener(topics = Topics.PAYMENT_COMMANDS, groupId = "payment-service")
    @Transactional
    public void onCommand(String payload) {
        PaymentCommand command = codec.read(payload, PaymentCommand.class);
        if (!idempotency.firstDelivery(command.messageId())) {
            return;
        }

        PaymentReply reply = switch (command) {
            case PaymentCommand.ProcessPayment p ->
                    switch (paymentService.charge(p.orderId(), p.customerId(), p.amount())) {
                        case ChargeOutcome.Charged c -> PaymentReply.PaymentCompleted.of(p.orderId(), c.paymentId());
                        case ChargeOutcome.Declined d -> PaymentReply.PaymentFailed.of(p.orderId(), d.reason());
                    };
            case PaymentCommand.RefundPayment r ->
                    PaymentReply.PaymentRefunded.of(r.orderId(), paymentService.refund(r.orderId()).orElse(null));
        };

        outbox.publish(Topics.PAYMENT_REPLIES, reply);
    }
}
