package com.carecircle.common;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Provides the application's notion of "now".
 *
 * <p>Code never calls {@code Instant.now()} directly; it asks the injected {@link Clock}.
 * In production this is the real UTC clock. Tests replace it with a clock they control,
 * so they can say "72 hours pass" (invite expiry) or "20 minutes pass" (escalation, milestone 6)
 * instantly instead of waiting.
 */
@Configuration
public class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
