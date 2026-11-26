package com.carecircle;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Adds a {@link MutableClock} to the test application. {@code @Primary} makes Spring inject it
 * wherever a {@code Clock} is needed, instead of the real clock from ClockConfig.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestClockConfiguration {

    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock();
    }
}
