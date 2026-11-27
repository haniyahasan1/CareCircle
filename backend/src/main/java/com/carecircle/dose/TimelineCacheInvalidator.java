package com.carecircle.dose;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Clears a circle's cached timeline once a change to it has committed.
 *
 * <p>Why wait for the commit? If the cache were cleared immediately, another request could read
 * the database before our transaction commits, see the <em>old</em> data, and put it back in
 * the cache, where it would stay. After the commit, the database has the new data, so any read
 * that starts from then on caches fresh data.
 *
 * <p>{@code @TransactionalEventListener(AFTER_COMMIT)} holds the event until the transaction
 * commits, and drops it if it rolls back (nothing changed, nothing to clear).
 * {@code HIGHEST_PRECEDENCE} makes this run before the WebSocket broadcast.
 *
 * <p>Known small gap: a read that started <em>before</em> the commit and finishes after this
 * eviction can still cache the old version. That needs two requests to interleave within
 * milliseconds; the cache TTL limits how long it could last.
 */
@Component
class TimelineCacheInvalidator {

    private final TimelineCache cache;

    TimelineCacheInvalidator(TimelineCache cache) {
        this.cache = cache;
    }

    @Order(Ordered.HIGHEST_PRECEDENCE)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void evict(TimelineChangedEvent event) {
        cache.evict(event.circleId());
    }
}
