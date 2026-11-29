package com.s2.saga.common.test;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.TimeZone;

/**
 * Base class for service integration tests: one real PostgreSQL and one real Kafka per test JVM
 * (singleton containers, started once and reused by every IT class in the module).
 *
 * Subclasses add {@code @SpringBootTest} themselves so Spring Boot finds the service's own application class.
 * Requires Docker.
 */
@SuppressWarnings({"rawtypes", "resource"})
public abstract class AbstractIntegrationTest {

    protected static final Duration TIMEOUT = Duration.ofSeconds(30);

    protected static final PostgreSQLContainer POSTGRES;
    protected static final KafkaContainer KAFKA;

    static {
        // Same reason as in the main() methods: Postgres 17 rejects legacy zone names such as Asia/Calcutta.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));
        KAFKA = new KafkaContainer(DockerImageName.parse("apache/kafka:4.1.0"));
        Startables.deepStart(POSTGRES, KAFKA).join();
    }

    @DynamicPropertySource
    static void infrastructureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        // Faster outbox relay so tests do not wait for the default 500 ms poll
        registry.add("saga.outbox.poll-interval-ms", () -> "100");
    }

    protected static KafkaTestClient kafka() {
        return new KafkaTestClient(KAFKA.getBootstrapServers());
    }
}
