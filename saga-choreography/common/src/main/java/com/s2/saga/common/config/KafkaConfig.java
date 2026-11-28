package com.s2.saga.common.config;

import com.s2.saga.common.contract.Topics;
import com.s2.saga.common.messaging.NonRetryableMessageException;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class KafkaConfig {

    /** Creates all saga topics on startup (idempotent). 3 partitions, keyed by orderId. */
    @Bean
    public KafkaAdmin.NewTopics sagaTopics() {
        return new KafkaAdmin.NewTopics(Topics.ALL.stream()
                .map(name -> TopicBuilder.name(name).partitions(3).replicas(1).build())
                .toArray(NewTopic[]::new));
    }

    /**
     * Retries a failing record 3 times (1s apart), then publishes it to a dead-letter topic.
     * Picked up automatically by Spring Boot's listener container factory.
     */
    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        DefaultErrorHandler handler = new DefaultErrorHandler(
                new DeadLetterPublishingRecoverer(template),
                new FixedBackOff(1_000L, 3L));
        handler.addNotRetryableExceptions(NonRetryableMessageException.class);
        return handler;
    }
}
