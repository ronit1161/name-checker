package com.usernamechecker.service;

import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.Cursor;
import org.springframework.stereotype.Service;

@Service
public class UsernameCacheService {
    private static final Logger logger = LoggerFactory.getLogger(UsernameCacheService.class);
    private static final String KEY_PREFIX = "username:availability:";
    private final StringRedisTemplate redis;
    private final Duration ttl;
    private final AvailabilityMetrics metrics;

    public UsernameCacheService(
            StringRedisTemplate redis,
            @Value("${app.redis.availability-cache-ttl:30s}") Duration ttl,
            AvailabilityMetrics metrics) {
        this.redis = redis;
        this.ttl = ttl;
        this.metrics = metrics;
    }

    public Optional<Boolean> getCachedAvailability(String username) {
        try {
            String value = redis.opsForValue().get(key(username));
            if ("AVAILABLE".equals(value)) {
                metrics.cacheHits.increment();
                return Optional.of(true);
            }
            if ("TAKEN".equals(value)) {
                metrics.cacheHits.increment();
                return Optional.of(false);
            }
            metrics.cacheMisses.increment();
            return Optional.empty();
        } catch (RuntimeException exception) {
            metrics.redisErrors.increment();
            logger.warn("Redis cache read failed; bypassing cache", exception);
            return Optional.empty();
        }
    }

    public void cacheAvailability(String username, boolean available) {
        try {
            redis.opsForValue().set(key(username), available ? "AVAILABLE" : "TAKEN", ttl);
        } catch (RuntimeException exception) {
            metrics.redisErrors.increment();
            logger.warn("Redis cache write failed; continuing without cache", exception);
        }
    }

    public void invalidateUsername(String username) {
        try {
            redis.delete(key(username));
        } catch (RuntimeException exception) {
            metrics.redisErrors.increment();
            logger.warn("Redis cache invalidation failed for username", exception);
        }
    }

    public void clearRelevantCache() {
        try {
            redis.execute((RedisCallback<Void>) connection -> {
                try (Cursor<byte[]> cursor = connection.scan(
                        ScanOptions.scanOptions().match(KEY_PREFIX + "*").count(500).build())) {
                    while (cursor.hasNext()) connection.keyCommands().del(cursor.next());
                }
                return null;
            });
        } catch (RuntimeException exception) {
            metrics.redisErrors.increment();
            logger.warn("Redis username availability cache clear failed", exception);
        }
    }

    static String key(String username) {
        return KEY_PREFIX + username;
    }
}
