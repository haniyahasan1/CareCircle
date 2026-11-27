package com.carecircle.dose;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Caches each circle's timeline in Redis.
 *
 * <h2>Layout: one Redis hash per circle</h2>
 * <pre>
 *   key   timeline:circle:42
 *   field 2026-11-27  ->  JSON list of TimelineEntry
 *   field 2026-11-28  ->  ...
 * </pre>
 * A schedule change can affect a week of dates. Because all of a circle's dates live under one
 * key, invalidating is a single {@code DEL} (O(1)) instead of searching for matching keys.
 *
 * <h2>What is cached</h2>
 * Only facts (which dose, due when, given by whom). Statuses like "late" depend on the current
 * time, so they're computed after reading from the cache, never stored in it.
 *
 * <h2>Redis is optional</h2>
 * A cache only makes things faster. If Redis is down, every method logs and carries on, and the
 * timeline is read from Postgres. Caregivers can still see doses.
 */
@Component
public class TimelineCache {

    private static final Logger log = LoggerFactory.getLogger(TimelineCache.class);
    private static final TypeReference<List<TimelineEntry>> ENTRY_LIST = new TypeReference<>() {
    };

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final DoseProperties properties;

    public TimelineCache(StringRedisTemplate redis, ObjectMapper objectMapper, DoseProperties properties) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public static String key(Long circleId) {
        return "timeline:circle:" + circleId;
    }

    public Optional<List<TimelineEntry>> get(Long circleId, LocalDate date) {
        try {
            Object json = redis.opsForHash().get(key(circleId), date.toString());
            return json == null ? Optional.empty() : Optional.of(objectMapper.readValue((String) json, ENTRY_LIST));
        } catch (Exception e) {
            log.warn("Timeline cache read failed, using the database instead: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public void put(Long circleId, LocalDate date, List<TimelineEntry> entries) {
        try {
            String key = key(circleId);
            redis.opsForHash().put(key, date.toString(), objectMapper.writeValueAsString(entries));
            // A safety net, not the main mechanism: entries are deleted on every change, but if an
            // eviction were ever lost (Redis briefly down) the stale data would still age out.
            redis.expire(key, properties.timelineCacheTtl());
        } catch (Exception e) {
            log.warn("Timeline cache write failed: {}", e.getMessage());
        }
    }

    /**
     * Forgets every cached date of this circle, once the current transaction has committed.
     *
     * <p>Why wait for the commit? If we deleted the cache entry immediately, another request
     * could read the database before our transaction commits, see the <em>old</em> data, and put
     * it back in the cache, where it would stay. After the commit, the database already has the
     * new data, so any read that starts from then on caches fresh data.
     *
     * <p>Known small gap: a read that started <em>before</em> the commit and finishes after the
     * eviction can still cache the old version. That needs two requests to interleave within
     * milliseconds, and the TTL limits how long it could last. Milestone 5's live updates also
     * refetch after every change. Closing it fully would need a version number per circle.
     */
    public void evictAfterCommit(Long circleId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evictNow(circleId);
                }
            });
        } else {
            evictNow(circleId);
        }
    }

    void evictNow(Long circleId) {
        try {
            redis.delete(key(circleId));
        } catch (Exception e) {
            log.error("Could not clear the cached timeline of circle {}; it expires within {}",
                    circleId, properties.timelineCacheTtl(), e);
        }
    }
}
