package com.usernamechecker.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

@EnabledIfEnvironmentVariable(named = "REDIS_TEST_URL", matches = "redis://.+")
class UsernameCacheServiceRedisIntegrationTest {
    private static LettuceConnectionFactory factory;
    private static StringRedisTemplate redis;
    private static UsernameCacheService cache;
    private static AvailabilityMetrics metrics;
    private static final String PREFIX = "RedisTest" + UUID.randomUUID().toString().replace("-", "");

    @BeforeAll
    static void connectToRedis() {
        URI uri = URI.create(System.getenv("REDIS_TEST_URL"));
        factory = new LettuceConnectionFactory(uri.getHost(), uri.getPort() < 0 ? 6379 : uri.getPort());
        factory.afterPropertiesSet();
        factory.start();
        redis = new StringRedisTemplate(factory);
        redis.afterPropertiesSet();
        metrics = new AvailabilityMetrics();
        cache = new UsernameCacheService(redis, Duration.ofMillis(150), metrics);
    }

    @AfterAll
    static void closeRedis() {
        if (factory != null) factory.destroy();
    }

    @Test
    void roundTripsExactCaseKeysAndInvalidates() {
        String upper = PREFIX + "Ronit";
        String lower = PREFIX + "ronit";
        cache.cacheAvailability(upper, false);
        cache.cacheAvailability(lower, true);

        assertEquals(Optional.of(false), cache.getCachedAvailability(upper));
        assertEquals(Optional.of(true), cache.getCachedAvailability(lower));
        assertTrue(metrics.cacheHits.sum() >= 2);

        cache.invalidateUsername(upper);
        assertTrue(cache.getCachedAvailability(upper).isEmpty());
    }

    @Test
    void entriesExpireAtConfiguredTtl() throws InterruptedException {
        String username = PREFIX + "Expires";
        cache.cacheAvailability(username, true);

        Thread.sleep(250);

        assertTrue(cache.getCachedAvailability(username).isEmpty());
    }
}
