package com.s2.saga;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

@SpringBootApplication
public class SagaOrchestratorApplication {
    public static void main(String[] args) {
        // Run the JVM in UTC: all timestamps are stored as timestamptz, and the Postgres JDBC driver
        // sends the JVM zone on connect (legacy names like Asia/Calcutta are rejected by Postgres 17).
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(SagaOrchestratorApplication.class, args);
    }
}
