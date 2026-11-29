package com.usernamechecker.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@EnabledIfEnvironmentVariable(named = "DB_TEST_URL", matches = ".+")
@EnabledIfEnvironmentVariable(named = "REDIS_TEST_URL", matches = "redis://.+")
class UsernameAvailabilityRedisMySqlIntegrationTest {
    private static final String SUFFIX = UUID.randomUUID().toString().replace("-", "");
    private static final String TAKEN = "RedisTaken" + SUFFIX;
    private static final String LOWER = "redistaken" + SUFFIX;
    private static final String UPPER = "REDISTAKEN" + SUFFIX;

    @Autowired private UsernameService service;
    @Autowired private AvailabilityMetrics metrics;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UsernameCacheService cache;
    @Autowired private StringRedisTemplate redis;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> System.getenv("DB_TEST_URL"));
        properties.add("spring.datasource.username", () -> System.getenv().getOrDefault("DB_TEST_USERNAME", "root"));
        properties.add("spring.datasource.password", () -> System.getenv().getOrDefault("DB_TEST_PASSWORD", ""));
        properties.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        URI redisUri = URI.create(System.getenv("REDIS_TEST_URL"));
        properties.add("spring.data.redis.host", redisUri::getHost);
        properties.add("spring.data.redis.port", () -> redisUri.getPort() < 0 ? 6379 : redisUri.getPort());
    }

    @BeforeEach
    void insertOneExactCase() {
        jdbc.update("INSERT INTO usernames (username) VALUES (?)", TAKEN);
    }

    @AfterEach
    void removeFixtureAndKeys() {
        jdbc.update("DELETE FROM usernames WHERE username IN (?, ?, ?)", TAKEN, LOWER, UPPER);
        cache.invalidateUsername(TAKEN);
        cache.invalidateUsername(LOWER);
        cache.invalidateUsername(UPPER);
    }

    @Test
    void cacheHitAvoidsSecondMysqlLookupAndCaseVariantsStayDistinct() {
        long queryCount = metrics.mysqlQueries.sum();
        long cacheHits = metrics.cacheHits.sum();

        assertFalse(service.checkAvailability(TAKEN).available());
        assertFalse(service.checkAvailability(TAKEN).available());
        assertTrue(service.checkAvailability(LOWER).available());
        assertTrue(service.checkAvailability(UPPER).available());

        assertTrue(metrics.mysqlQueries.sum() - queryCount == 3);
        assertTrue(metrics.cacheHits.sum() - cacheHits == 1);
        assertEqualsRedisValue(TAKEN, "TAKEN");
        assertEqualsRedisValue(LOWER, "AVAILABLE");
        assertEqualsRedisValue(UPPER, "AVAILABLE");
    }

    private void assertEqualsRedisValue(String username, String expected) {
        org.junit.jupiter.api.Assertions.assertEquals(
                expected, redis.opsForValue().get("username:availability:" + username));
    }
}
