package com.usernamechecker.service;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.usernamechecker.repository.UsernameRepository;
import java.net.URI;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "DB_TEST_URL", matches = ".+")
@EnabledIfEnvironmentVariable(named = "REDIS_TEST_URL", matches = "redis://.+")
class UsernameBloomInitializationRedisMySqlIntegrationTest {
    private static final String FILTER_NAME = "username:bloom:integration:" + UUID.randomUUID();
    private static final String READY_KEY = FILTER_NAME + ":ready";

    @Autowired
    private UsernameBloomFilterService bloom;

    @Autowired
    private UsernameRepository repository;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private RedissonClient redisson;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> System.getenv("DB_TEST_URL"));
        properties.add("spring.datasource.username", () -> System.getenv().getOrDefault("DB_TEST_USERNAME", "root"));
        properties.add("spring.datasource.password", () -> System.getenv().getOrDefault("DB_TEST_PASSWORD", ""));
        properties.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        URI redisUri = URI.create(System.getenv("REDIS_TEST_URL"));
        properties.add("spring.data.redis.host", redisUri::getHost);
        properties.add("spring.data.redis.port", () -> redisUri.getPort() < 0 ? 6379 : redisUri.getPort());
        properties.add("app.bloom.name", () -> FILTER_NAME);
        properties.add("app.bloom.enabled", () -> true);
        properties.add("app.bloom.ready-key", () -> READY_KEY);
        properties.add("app.bloom.initialization-batch-size", () -> 2);
    }

    @Test
    void loadsExistingMySqlNamesInBoundedBatchesAndCanRebuildIncompatibleMarker() {
        assertTrue(bloom.isReady());
        repository.findByIdGreaterThanOrderByIdAsc(0L, PageRequest.of(0, 10)).forEach(
                username -> assertTrue(bloom.mightContain(username.getUsername())));

        redis.opsForValue().set(READY_KEY, "incompatible-configuration");
        bloom.initialize();

        assertTrue(bloom.isReady());
        repository.findByIdGreaterThanOrderByIdAsc(0L, PageRequest.of(0, 10)).forEach(
                username -> assertTrue(bloom.mightContain(username.getUsername())));
    }

    @Test
    void reusesPersistedCompletedFilter() {
        bloom.initialize();
        assertTrue(bloom.isReady());
    }

    @Test
    void missingRedisFilterAndMarkerFallBackThenRebuildFromMysql() {
        redisson.getBloomFilter(FILTER_NAME).delete();
        redis.delete(READY_KEY);

        assertFalse(bloom.isReady());
        bloom.initialize();

        assertTrue(bloom.isReady());
        repository.findByIdGreaterThanOrderByIdAsc(0L, PageRequest.of(0, 10)).forEach(
                username -> assertTrue(bloom.mightContain(username.getUsername())));
    }

    @AfterAll
    void cleanUpOnlyThisTestFilter() {
        redisson.getBloomFilter(FILTER_NAME).delete();
        redis.delete(READY_KEY);
    }
}
