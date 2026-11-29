package com.s2.saga.common.test;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Plain kafka-clients helper for tests: send a raw JSON message, and wait for a message of a given
 * type for a given order. Each read uses a fresh consumer group from the earliest offset, so tests
 * never miss a message that was published before they started listening.
 */
public final class KafkaTestClient {

    private final String bootstrapServers;

    public KafkaTestClient(String bootstrapServers) {
        this.bootstrapServers = bootstrapServers;
    }

    public void send(String topic, UUID orderId, String payload) {
        Map<String, Object> props = Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(props)) {
            producer.send(new ProducerRecord<>(topic, orderId.toString(), payload)).get();
        } catch (Exception e) {
            throw new IllegalStateException("Could not send test message to " + topic, e);
        }
    }

    /** Waits until a message with the given type and orderId appears on the topic and returns its JSON. */
    public String awaitMessage(String topic, UUID orderId, String type, Duration timeout) {
        List<String> found = collect(topic, orderId, type, timeout, true);
        if (found.isEmpty()) {
            throw new AssertionError("No " + type + " for order " + orderId + " on " + topic + " within " + timeout);
        }
        return found.getFirst();
    }

    /** Reads the topic for the whole window and returns every matching message (for duplicate checks). */
    public List<String> allMessages(String topic, UUID orderId, String type, Duration window) {
        return collect(topic, orderId, type, window, false);
    }

    private List<String> collect(String topic, UUID orderId, String type, Duration window, boolean stopAtFirst) {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false,
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        String orderMarker = "\"orderId\":\"" + orderId + "\"";
        String typeMarker = "\"type\":\"" + type + "\"";
        List<String> matches = new ArrayList<>();
        Instant deadline = Instant.now().plus(window);
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(topic));
            while (Instant.now().isBefore(deadline)) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(200))) {
                    String value = record.value();
                    if (value != null && value.contains(orderMarker) && value.contains(typeMarker)) {
                        matches.add(value);
                        if (stopAtFirst) {
                            return matches;
                        }
                    }
                }
            }
        }
        return matches;
    }
}
