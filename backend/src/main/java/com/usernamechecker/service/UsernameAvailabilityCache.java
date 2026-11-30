package com.usernamechecker.service;

import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Best-effort Redis cache for normalized username availability results. */
@Component
public class UsernameAvailabilityCache {
    private static final Logger logger = LoggerFactory.getLogger(UsernameAvailabilityCache.class);
    private static final String KEY_PREFIX = "username:availability:v1:";
    private static final String AVAILABLE = "AVAILABLE";
    private static final String TAKEN = "TAKEN";

    private final StringRedisTemplate redis;
    private final Duration ttl;

    public UsernameAvailabilityCache(
            StringRedisTemplate redis,
            @Value("${app.redis.availability-cache-ttl:30s}") Duration ttl) {
        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("Availability cache TTL must be positive");
        }
        this.redis = redis;
        this.ttl = ttl;
    }

    public Optional<Boolean> get(String normalizedUsername) {
        return lookup(normalizedUsername).value();
    }

    public CacheLookup lookup(String normalizedUsername) {
        try {
            String value = redis.opsForValue().get(key(normalizedUsername));
            if (AVAILABLE.equals(value)) {
                return new CacheLookup(Optional.of(true), UsernameAvailabilityResult.CacheStatus.HIT);
            }
            if (TAKEN.equals(value)) {
                return new CacheLookup(Optional.of(false), UsernameAvailabilityResult.CacheStatus.HIT);
            }
        } catch (RuntimeException exception) {
            logger.warn("Redis availability cache read failed; continuing without cache", exception);
            return new CacheLookup(Optional.empty(), UsernameAvailabilityResult.CacheStatus.UNAVAILABLE);
        }
        return new CacheLookup(Optional.empty(), UsernameAvailabilityResult.CacheStatus.MISS);
    }

    public void put(String normalizedUsername, boolean available) {
        try {
            redis.opsForValue().set(key(normalizedUsername), available ? AVAILABLE : TAKEN, ttl);
        } catch (RuntimeException exception) {
            logger.warn("Redis availability cache write failed; continuing without cache", exception);
        }
    }

    /** Exposed for future registration and for cleaning up test fixtures. */
    public void invalidate(String normalizedUsername) {
        try {
            redis.delete(key(normalizedUsername));
        } catch (RuntimeException exception) {
            logger.warn("Redis availability cache invalidation failed", exception);
        }
    }

    private String key(String normalizedUsername) {
        return KEY_PREFIX + normalizedUsername;
    }

    public record CacheLookup(Optional<Boolean> value, UsernameAvailabilityResult.CacheStatus status) {
    }
}
