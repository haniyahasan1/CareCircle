package com.carecircle;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point of the CareCircle API.
 *
 * <p>{@code @SpringBootApplication} turns on three things:
 * <ul>
 *   <li>component scanning: every class annotated with @Component, @Service, @RestController, ...
 *       in this package or below is created and managed by Spring,</li>
 *   <li>auto-configuration: Spring Boot sets up a DataSource, Flyway, Tomcat, etc. based on the
 *       libraries on the classpath and the settings in application.yml,</li>
 *   <li>this class is itself a configuration class.</li>
 * </ul>
 * That's why this class must sit at the root package ({@code com.carecircle}): the feature
 * packages below it are only scanned because they're inside it.
 *
 * <p>{@code @ConfigurationPropertiesScan} finds records annotated with
 * {@code @ConfigurationProperties} (e.g. JwtProperties) and fills them from application.yml.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class CareCircleApplication {

    public static void main(String[] args) {
        SpringApplication.run(CareCircleApplication.class, args);
    }
}
