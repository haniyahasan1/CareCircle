package com.carecircle.dose;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs dose generation every night, and once when the app starts (in case it was down
 * overnight). Running it more often than needed is harmless: it's idempotent.
 *
 * <p>If several copies of the app run in production, each one runs this job. That's still
 * correct because of the unique constraint, just duplicated work; a lock such as ShedLock would
 * make only one copy run it.
 */
@Component
class DoseGenerationJob {

    private final DoseGenerator generator;

    DoseGenerationJob(DoseGenerator generator) {
        this.generator = generator;
    }

    /** Cron fields: second minute hour day-of-month month day-of-week. Default 03:00 UTC daily. */
    @Scheduled(cron = "${carecircle.doses.generation-cron}", zone = "UTC")
    void nightly() {
        generator.generateUpcoming();
    }

    @EventListener(ApplicationReadyEvent.class)
    void atStartup() {
        generator.generateUpcoming();
    }
}
