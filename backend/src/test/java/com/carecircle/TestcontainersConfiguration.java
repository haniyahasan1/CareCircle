package com.carecircle;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Starts a real, throwaway Postgres in Docker for integration tests.
 *
 * <p>{@code @ServiceConnection} tells Spring Boot to point the app's DataSource at this
 * container (random port, generated password) instead of the values in application.yml.
 * Because it's a Spring bean, the container is started once and reused by every test class
 * that imports this configuration and shares the same Spring context.
 *
 * <p>Using the same database engine as production (not an in-memory H2) means our Flyway SQL,
 * constraints and, later, locking behaviour are tested for real.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer<?> postgresContainer() {
        // Same major version as docker-compose.yml
        return new PostgreSQLContainer<>("postgres:17-alpine");
    }
}
