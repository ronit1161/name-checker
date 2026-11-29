package com.usernamechecker.service;

import com.usernamechecker.entity.Username;
import com.usernamechecker.repository.UsernameRepository;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class UsernameBloomFilterService {
    private static final Logger logger = LoggerFactory.getLogger(UsernameBloomFilterService.class);
    private final UsernameRepository repository;
    private final ObjectProvider<RedissonClient> redissonProvider;
    private final StringRedisTemplate redis;
    private final String name;
    private final boolean enabled;
    private final String readyKey;
    private final long expectedInsertions;
    private final double falsePositiveProbability;
    private final int batchSize;
    private final Duration initializationTimeout;
    private final AtomicBoolean ready = new AtomicBoolean(false);
    private final AtomicReference<String> initializationState = new AtomicReference<>("NOT_STARTED");
    private volatile RBloomFilter<String> filter;

    public UsernameBloomFilterService(
            UsernameRepository repository,
            ObjectProvider<RedissonClient> redissonProvider,
            StringRedisTemplate redis,
            @Value("${app.bloom.name:username:existence:v1}") String name,
            @Value("${app.bloom.enabled:true}") boolean enabled,
            @Value("${app.bloom.ready-key:username:bloom:ready}") String readyKey,
            @Value("${app.bloom.expected-insertions:100000}") long expectedInsertions,
            @Value("${app.bloom.false-positive-probability:0.01}") double falsePositiveProbability,
            @Value("${app.bloom.initialization-batch-size:500}") int batchSize,
            @Value("${app.bloom.initialization-timeout:10m}") Duration initializationTimeout) {
        this.repository = repository;
        this.redissonProvider = redissonProvider;
        this.redis = redis;
        this.name = name;
        this.enabled = enabled;
        this.readyKey = readyKey;
        this.expectedInsertions = expectedInsertions;
        this.falsePositiveProbability = falsePositiveProbability;
        this.batchSize = batchSize;
        this.initializationTimeout = initializationTimeout;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initialize() {
        if (!enabled) {
            ready.set(false);
            initializationState.set("DISABLED");
            return;
        }
        ready.set(false);
        initializationState.set("INITIALIZING");
        long started = System.nanoTime();
        long processed = 0;
        RLock lock = null;
        try {
            if (expectedInsertions < 1 || batchSize < 1 || falsePositiveProbability <= 0 || falsePositiveProbability >= 1) {
                throw new IllegalStateException("Invalid Bloom Filter settings");
            }
            RedissonClient redisson = redissonProvider.getObject();
            lock = redisson.getLock(name + ":initialization-lock");
            if (!lock.tryLock(initializationTimeout.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("Timed out waiting for Bloom Filter initialization lock");
            }
            filter = redisson.getBloomFilter(name);
            String signature = signature();
            String persistedReady = redis.opsForValue().get(readyKey);
            boolean compatible = false;
            if (signature.equals(persistedReady)) {
                try {
                    compatible = filter.getExpectedInsertions() == expectedInsertions
                            && Double.compare(filter.getFalseProbability(), falsePositiveProbability) == 0;
                } catch (RuntimeException incompleteFilter) {
                    logger.warn("Persisted Bloom Filter metadata is missing; rebuilding {}", name);
                }
            }
            if (compatible) {
                ready.set(true);
                initializationState.set("READY");
                logger.info("Reused compatible persisted Bloom Filter {}", name);
                return;
            }

            ready.set(false);
            redis.delete(readyKey);
            filter.delete();
            if (!filter.tryInit(expectedInsertions, falsePositiveProbability)) {
                throw new IllegalStateException("Could not initialize a clean Bloom Filter");
            }
            long lastId = 0;
            long deadline = System.nanoTime() + initializationTimeout.toNanos();
            while (true) {
                if (System.nanoTime() > deadline) throw new IllegalStateException("Bloom Filter population timed out");
                List<Username> batch = repository.findByIdGreaterThanOrderByIdAsc(
                        lastId, PageRequest.of(0, batchSize));
                if (batch.isEmpty()) break;
                for (Username username : batch) {
                    filter.add(username.getUsername());
                    lastId = username.getId();
                    processed++;
                }
            }
            redis.opsForValue().set(readyKey, signature);
            ready.set(true);
            initializationState.set("READY");
            logger.info("Bloom Filter {} initialized: {} usernames in {} ms", name, processed,
                    (System.nanoTime() - started) / 1_000_000);
        } catch (Exception exception) {
            ready.set(false);
            initializationState.set("FAILED");
            logger.error("Bloom Filter initialization failed after {} usernames in {} ms; negatives disabled", processed,
                    (System.nanoTime() - started) / 1_000_000, exception);
        } finally {
            try {
                if (lock != null && lock.isHeldByCurrentThread()) lock.unlock();
            } catch (RuntimeException exception) {
                logger.warn("Could not release Bloom Filter initialization lock", exception);
            }
        }
    }

    @org.springframework.scheduling.annotation.Scheduled(
            fixedDelayString = "${app.bloom.initialization-retry-delay-ms:30000}")
    public void retryInitializationWhenUnavailable() {
        if (enabled && !isReady()) initialize();
    }

    public boolean mightContain(String username) {
        RBloomFilter<String> active = filter;
        if (!isReady() || active == null) throw new IllegalStateException("Bloom Filter is not ready");
        return active.contains(username);
    }

    public void add(String username) {
        RBloomFilter<String> active = filter;
        if (active == null) throw new IllegalStateException("Bloom Filter is not initialized");
        active.add(username);
    }

    public boolean isReady() {
        if (!ready.get()) return false;
        try {
            RBloomFilter<String> active = filter;
            if (active != null
                    && signature().equals(redis.opsForValue().get(readyKey))
                    && active.getExpectedInsertions() == expectedInsertions
                    && Double.compare(active.getFalseProbability(), falsePositiveProbability) == 0) {
                return true;
            }
        } catch (RuntimeException exception) {
            logger.warn("Cannot verify Bloom Filter metadata; using MySQL", exception);
        }
        ready.set(false);
        initializationState.set("NOT_READY");
        return false;
    }

    public long getExpectedInsertions() {
        return expectedInsertions;
    }

    public Map<String, Object> getConfigurationInformation() {
        return Map.of("name", name, "enabled", enabled, "expectedInsertions", expectedInsertions,
                "falsePositiveProbability", falsePositiveProbability,
                "batchSize", batchSize, "ready", isReady(),
                "initializationState", initializationState.get());
    }

    private String signature() {
        return name + ":" + expectedInsertions + ":" + falsePositiveProbability + ":" + batchSize;
    }
}
