package com.carecircle.common;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on {@code @Scheduled} methods (e.g. the nightly dose generation job). Without this
 * annotation Spring would ignore them silently.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
