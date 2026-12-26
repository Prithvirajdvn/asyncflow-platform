package com.asyncflow.testsupport;

import java.util.TimeZone;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Single shared PostgreSQL container for the entire test JVM (singleton container pattern).
 * Started once in the static initializer and reused across every Spring/JPA test class so the
 * container startup cost is paid only once. Testcontainers' Ryuk sidecar stops and removes it
 * automatically when the JVM exits.
 *
 * Uses postgres:16 to match docker-compose.yml. Requires Docker running (Docker Desktop + WSL 2 on Windows).
 */
public final class PostgresTestContainer {

    private static final PostgreSQLContainer<?> CONTAINER = new PostgreSQLContainer<>("postgres:16")
            .withDatabaseName("asyncflow_test")
            .withUsername("asyncflow")
            .withPassword("asyncflow");

    static {
        // Windows JVMs can report legacy timezone IDs (e.g. "Asia/Calcutta") that PostgreSQL 16 rejects.
        // Forcing UTC matches hibernate.jdbc.time_zone=UTC and works in both Maven and IntelliJ test runs.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        CONTAINER.start();
    }

    private PostgresTestContainer() {
    }

    public static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", CONTAINER::getJdbcUrl);
        registry.add("spring.datasource.username", CONTAINER::getUsername);
        registry.add("spring.datasource.password", CONTAINER::getPassword);
    }
}
