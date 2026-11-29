package com.s2.saga.orchestrator.messaging;

import com.s2.saga.common.contract.OrderCommand;
import com.s2.saga.common.contract.OrderEvent;
import com.s2.saga.common.contract.PaymentCommand;
import com.s2.saga.common.contract.PaymentReply;
import com.s2.saga.common.contract.SagaMessage;
import com.s2.saga.common.contract.ShippingAddress;
import com.s2.saga.common.contract.ShippingCommand;
import com.s2.saga.common.contract.ShippingReply;
import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.IdempotencyGuard;
import com.s2.saga.common.messaging.JsonCodec;
import com.s2.saga.common.messaging.OutboxPublisher;
import com.s2.saga.common.test.TestJson;
import com.s2.saga.orchestrator.domain.SagaInstance;
import com.s2.saga.orchestrator.domain.SagaInstanceRepository;
import com.s2.saga.orchestrator.domain.SagaState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Checks the orchestrator's decision table: for each reply, the next state and the next command. */
class OrderCreationSagaOrchestratorTest {

    private final JsonCodec codec = TestJson.codec();
    private final IdempotencyGuard idempotency = mock(IdempotencyGuard.class);
    private final SagaInstanceRepository sagas = mock(SagaInstanceRepository.class);
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final OrderCreationSagaOrchestrator orchestrator =
            new OrderCreationSagaOrchestrator(codec, idempotency, sagas, outbox);

    private final UUID orderId = UUID.randomUUID();
    private final ShippingAddress address = new ShippingAddress("12 MG Road", "Bengaluru", "560001");
    private SagaInstance saga;

    @BeforeEach
    void setUp() {
        when(idempotency.firstDelivery(any())).thenReturn(true);
        when(sagas.save(any(SagaInstance.class))).thenAnswer(inv -> inv.getArgument(0));
        saga = SagaInstance.start(orderId, "C-1001", new BigDecimal("450.00"), address);
        when(sagas.findByOrderId(orderId)).thenReturn(Optional.of(saga));
    }

    private SagaMessage published(String topic) {
        ArgumentCaptor<SagaMessage> msg = ArgumentCaptor.forClass(SagaMessage.class);
        verify(outbox).publish(eq(topic), msg.capture());
        return msg.getValue();
    }

    @Test
    void orderCreatedStartsSagaAndSendsProcessPayment() {
        when(sagas.existsByOrderId(orderId)).thenReturn(false);

        orchestrator.onOrderEvent(codec.write(OrderEvent.OrderCreated.of(orderId, "C-1001", new BigDecimal("450.00"), address)));

        verify(sagas).save(any(SagaInstance.class));
        assertThat(published(Topics.PAYMENT_COMMANDS)).isInstanceOfSatisfying(PaymentCommand.ProcessPayment.class, c -> {
            assertThat(c.orderId()).isEqualTo(orderId);
            assertThat(c.customerId()).isEqualTo("C-1001");
            assertThat(c.amount()).isEqualByComparingTo("450.00");
        });
    }

    @Test
    void secondOrderCreatedForSameOrderDoesNotStartAnotherSaga() {
        when(sagas.existsByOrderId(orderId)).thenReturn(true);

        orchestrator.onOrderEvent(codec.write(OrderEvent.OrderCreated.of(orderId, "C-1001", BigDecimal.TEN, address)));

        verify(sagas, never()).save(any());
        verifyNoInteractions(outbox);
    }

    @Test
    void paymentCompletedMovesToShippingAndSendsInitiateShipping() {
        UUID paymentId = UUID.randomUUID();

        orchestrator.onPaymentReply(codec.write(PaymentReply.PaymentCompleted.of(orderId, paymentId)));

        assertThat(saga.getState()).isEqualTo(SagaState.SHIPPING_PENDING);
        assertThat(saga.getPaymentId()).isEqualTo(paymentId);
        assertThat(published(Topics.SHIPPING_COMMANDS)).isInstanceOfSatisfying(ShippingCommand.InitiateShipping.class,
                c -> assertThat(c.shippingAddress()).isEqualTo(address));
    }

    @Test
    void paymentFailedEndsSagaAndCancelsOrder() {
        orchestrator.onPaymentReply(codec.write(PaymentReply.PaymentFailed.of(orderId, "no money")));

        assertThat(saga.getState()).isEqualTo(SagaState.FAILED);
        assertThat(published(Topics.ORDER_COMMANDS)).isInstanceOfSatisfying(OrderCommand.CancelOrder.class,
                c -> assertThat(c.reason()).isEqualTo("no money"));
    }

    @Test
    void orderShippedCompletesSagaAndOrder() {
        saga.paymentCompleted(UUID.randomUUID());

        orchestrator.onShippingReply(codec.write(ShippingReply.OrderShipped.of(orderId, "TRK-1")));

        assertThat(saga.getState()).isEqualTo(SagaState.COMPLETED);
        assertThat(published(Topics.ORDER_COMMANDS)).isInstanceOfSatisfying(OrderCommand.CompleteOrder.class,
                c -> assertThat(c.trackingNumber()).isEqualTo("TRK-1"));
    }

    @Test
    void shippingFailedStartsCompensationWithRefund() {
        saga.paymentCompleted(UUID.randomUUID());

        orchestrator.onShippingReply(codec.write(ShippingReply.ShippingFailed.of(orderId, "bad pincode")));

        assertThat(saga.getState()).isEqualTo(SagaState.COMPENSATING);
        assertThat(published(Topics.PAYMENT_COMMANDS)).isInstanceOf(PaymentCommand.RefundPayment.class);
    }

    @Test
    void paymentRefundedFinishesCompensationAndCancelsOrder() {
        saga.paymentCompleted(UUID.randomUUID());
        saga.shippingFailed("bad pincode");

        orchestrator.onPaymentReply(codec.write(PaymentReply.PaymentRefunded.of(orderId, UUID.randomUUID())));

        assertThat(saga.getState()).isEqualTo(SagaState.COMPENSATED);
        assertThat(published(Topics.ORDER_COMMANDS)).isInstanceOfSatisfying(OrderCommand.CancelOrder.class,
                c -> assertThat(c.reason()).contains("bad pincode").contains("refunded"));
    }

    @Test
    void outOfOrderReplyIsRejectedSoItGoesToRetryAndDeadLetter() {
        // OrderShipped while still waiting for payment: the state machine refuses it
        assertThatThrownBy(() -> orchestrator.onShippingReply(codec.write(ShippingReply.OrderShipped.of(orderId, "TRK-1"))))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(outbox);
    }

    @Test
    void duplicateReplyIsIgnored() {
        when(idempotency.firstDelivery(any())).thenReturn(false);

        orchestrator.onPaymentReply(codec.write(PaymentReply.PaymentCompleted.of(orderId, UUID.randomUUID())));

        assertThat(saga.getState()).isEqualTo(SagaState.PAYMENT_PENDING);
        verifyNoInteractions(outbox);
    }
}
