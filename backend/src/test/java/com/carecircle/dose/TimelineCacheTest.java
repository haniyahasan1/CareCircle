package com.carecircle.dose;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The cache must never break the timeline: if Redis is unreachable, reads miss (so the service
 * falls back to Postgres) and writes or evictions just log. Mockito plays a broken Redis.
 * The working path (real Redis) is covered by TimelineIT.
 */
class TimelineCacheTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private TimelineCache cache;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void redisIsDown() {
        RedisConnectionFailureException down = new RedisConnectionFailureException("Connection refused");
        HashOperations<String, Object, Object> hashes = mock(HashOperations.class);
        when(redis.<Object, Object>opsForHash()).thenReturn(hashes);
        when(hashes.get(any(), any())).thenThrow(down);
        doThrow(down).when(hashes).put(any(), any(), any());
        when(redis.delete(any(String.class))).thenThrow(down);

        cache = new TimelineCache(redis, new ObjectMapper().findAndRegisterModules(),
                new DoseProperties("-", 7, Duration.ofHours(1)));
    }

    @Test
    void aFailedReadIsACacheMiss() {
        assertThat(cache.get(1L, LocalDate.parse("2027-01-04"))).isEmpty();
    }

    @Test
    void failedWritesAndEvictionsDontThrow() {
        assertThatCode(() -> cache.put(1L, LocalDate.parse("2027-01-04"), new TimelineDtos.CachedDay(List.of(), List.of()))).doesNotThrowAnyException();
        assertThatCode(() -> cache.evict(1L)).doesNotThrowAnyException();
    }
}
