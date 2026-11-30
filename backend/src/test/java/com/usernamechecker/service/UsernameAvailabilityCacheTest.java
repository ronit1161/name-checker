package com.usernamechecker.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class UsernameAvailabilityCacheTest {
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final UsernameAvailabilityCache cache = new UsernameAvailabilityCache(redis, Duration.ofSeconds(20));

    @Test
    void readsAvailableCacheValue() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("username:availability:v1:rohan123")).thenReturn("AVAILABLE");

        assertEquals(Optional.of(true), cache.get("rohan123"));
    }

    @Test
    void treatsMissingAndInvalidValuesAsCacheMisses() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("username:availability:v1:rohan123")).thenReturn(null);

        assertEquals(Optional.empty(), cache.get("rohan123"));
    }

    @Test
    void redisReadFailureFallsBackToCacheMiss() {
        when(redis.opsForValue()).thenThrow(new IllegalStateException("redis unavailable"));

        assertEquals(Optional.empty(), cache.get("rohan123"));
    }

    @Test
    void writesWithConfiguredTtl() {
        when(redis.opsForValue()).thenReturn(values);

        cache.put("rohan123", false);

        verify(values).set("username:availability:v1:rohan123", "TAKEN", Duration.ofSeconds(20));
    }
}
