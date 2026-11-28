package com.s2.saga.common.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Polls the outbox and publishes pending rows to Kafka (keyed by orderId so all
 * messages of one saga land on the same partition, in order).
 * Delivery is at-least-once: consumers are idempotent via {@link IdempotencyGuard}.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final int batchSize;
    private final Duration retention;

    public OutboxRelay(OutboxEventRepository repository,
                       KafkaTemplate<String, String> kafkaTemplate,
                       @Value("${saga.outbox.batch-size:100}") int batchSize,
                       @Value("${saga.outbox.retention-hours:168}") long retentionHours) {
        this.repository = repository;
        this.kafkaTemplate = kafkaTemplate;
        this.batchSize = batchSize;
        this.retention = Duration.ofHours(retentionHours);
    }

    @Scheduled(fixedDelayString = "${saga.outbox.poll-interval-ms:500}")
    @Transactional
    public void relay() {
        List<OutboxEvent> batch = repository.lockNextBatch(batchSize);
        for (OutboxEvent event : batch) {
            send(event);
            event.markPublished();
        }
        if (!batch.isEmpty()) {
            log.debug("Relayed {} outbox event(s)", batch.size());
        }
    }

    @Scheduled(cron = "${saga.outbox.purge-cron:0 0 * * * *}")
    @Transactional
    public void purgePublished() {
        int deleted = repository.deletePublishedBefore(Instant.now().minus(retention));
        if (deleted > 0) {
            log.info("Purged {} published outbox event(s)", deleted);
        }
    }

    private void send(OutboxEvent event) {
        try {
            kafkaTemplate.send(event.getTopic(), event.getMessageKey(), event.getPayload())
                    .get(10, TimeUnit.SECONDS);
            log.info("Published {} -> {} (orderId={})", event.getMessageType(), event.getTopic(), event.getAggregateId());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing outbox event " + event.getId(), e);
        } catch (ExecutionException | TimeoutException e) {
            // Roll back so the row stays unpublished and is retried on the next poll.
            throw new IllegalStateException("Kafka publish failed for outbox event " + event.getId(), e);
        }
    }
}
