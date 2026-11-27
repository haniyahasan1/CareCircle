package com.carecircle.common.idempotency;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Once a day, forgets idempotency keys older than 24 hours. */
@Component
class IdempotencyKeyCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyKeyCleanupJob.class);

    private final IdempotencyKeys keys;

    IdempotencyKeyCleanupJob(IdempotencyKeys keys) {
        this.keys = keys;
    }

    @Scheduled(cron = "${carecircle.idempotency.cleanup-cron}", zone = "UTC")
    void deleteExpiredKeys() {
        log.info("Deleted {} expired idempotency keys", keys.deleteExpired());
    }
}
