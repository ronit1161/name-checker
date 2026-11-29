package com.usernamechecker.service;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.Redisson;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;

@EnabledIfEnvironmentVariable(named = "REDIS_TEST_URL", matches = "redis://.+")
class RedissonBloomFilterRedisIntegrationTest {
    @Test
    void storesMembershipConfigurationAndStateAcrossClientRestart() {
        URI uri = URI.create(System.getenv("REDIS_TEST_URL"));
        String name = "username:bloom:integration:" + UUID.randomUUID();
        RedissonClient firstClient = client(uri);
        try {
            RBloomFilter<String> filter = firstClient.getBloomFilter(name);
            assertTrue(filter.tryInit(10_000, 0.005));
            assertTrue(filter.add("Ronit"));
            assertTrue(filter.add("ronit"));
            assertTrue(filter.getExpectedInsertions() == 10_000);
            assertTrue(filter.getFalseProbability() == 0.005d);
            assertTrue(filter.contains("Ronit"));
            assertTrue(filter.contains("ronit"));
            filter.contains("RONIT"); // A positive here is an allowed Bloom false positive.
        } finally {
            firstClient.shutdown();
        }

        RedissonClient restartedClient = client(uri);
        try {
            RBloomFilter<String> persisted = restartedClient.getBloomFilter(name);
            assertTrue(persisted.contains("Ronit"));
            assertTrue(persisted.contains("ronit"));
            persisted.delete();
        } finally {
            restartedClient.shutdown();
        }
    }

    private RedissonClient client(URI uri) {
        Config config = new Config();
        config.useSingleServer().setAddress("redis://" + uri.getHost() + ":" + (uri.getPort() < 0 ? 6379 : uri.getPort()));
        return Redisson.create(config);
    }
}
