package com.carecircle;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

/**
 * Starts a real, throwaway Postgres, Redis and RabbitMQ in Docker for integration tests.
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

    /** Same image as docker-compose.yml. */
    @Bean
    @ServiceConnection
    RabbitMQContainer rabbitContainer() {
        return new RabbitMQContainer("rabbitmq:4-management-alpine");
    }

    /**
     * Redis has no dedicated Testcontainers class here, so a generic container is used.
     * {@code name = "redis"} tells Spring Boot what it is, so it can wire up the connection.
     */
    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redisContainer() {
        return new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    }
}
