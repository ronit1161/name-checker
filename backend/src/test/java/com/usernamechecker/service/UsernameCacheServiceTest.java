package com.usernamechecker.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class UsernameCacheServiceTest {
    private StringRedisTemplate redis;
    private ValueOperations<String, String> values;
    private UsernameCacheService cache;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        cache = new UsernameCacheService(redis, Duration.ofSeconds(30), new AvailabilityMetrics());
    }

    @Test
    void readsCachedAvailability() {
        when(values.get("username:availability:Ronit")).thenReturn("TAKEN");

        assertEquals(Optional.of(false), cache.getCachedAvailability("Ronit"));
    }

    @Test
    void cacheMissReturnsEmpty() {
        when(values.get("username:availability:ronit")).thenReturn(null);

        assertTrue(cache.getCachedAvailability("ronit").isEmpty());
    }

    @Test
    void preservesCaseAndAppliesTtl() {
        cache.cacheAvailability("Ronit", false);

        verify(values).set("username:availability:Ronit", "TAKEN", Duration.ofSeconds(30));
    }

    @Test
    void invalidatesExactUsernameKey() {
        cache.invalidateUsername("Ronit");

        verify(redis).delete("username:availability:Ronit");
    }

    @Test
    void redisErrorSafelyActsAsCacheMiss() {
        when(redis.opsForValue()).thenThrow(new IllegalStateException("Redis down"));

        assertTrue(cache.getCachedAvailability("ronit").isEmpty());
    }

    @Test
    void redisWriteFailureDoesNotFailAvailabilityRequest() {
        when(redis.opsForValue()).thenThrow(new IllegalStateException("Redis timeout"));

        assertDoesNotThrow(() -> cache.cacheAvailability("ronit", true));
    }
}
