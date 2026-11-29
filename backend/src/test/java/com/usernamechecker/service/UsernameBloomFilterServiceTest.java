package com.usernamechecker.service;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.usernamechecker.entity.Username;
import com.usernamechecker.repository.UsernameRepository;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.beans.factory.ObjectProvider;

class UsernameBloomFilterServiceTest {
    private UsernameRepository repository;
    private RedissonClient redisson;
    private ObjectProvider<RedissonClient> redissonProvider;
    private StringRedisTemplate redis;
    private ValueOperations<String, String> values;
    private RLock lock;
    private RBloomFilter<String> filter;
    private UsernameBloomFilterService bloom;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() throws InterruptedException {
        repository = mock(UsernameRepository.class);
        redisson = mock(RedissonClient.class);
        redissonProvider = mock(ObjectProvider.class);
        redis = mock(StringRedisTemplate.class);
        values = mock(ValueOperations.class);
        lock = mock(RLock.class);
        filter = mock(RBloomFilter.class);
        when(redis.opsForValue()).thenReturn(values);
        when(redisson.getLock("username:existence:v1:initialization-lock")).thenReturn(lock);
        when(redisson.<String>getBloomFilter("username:existence:v1")).thenReturn(filter);
        when(redissonProvider.getObject()).thenReturn(redisson);
        when(lock.tryLock(10_000L, java.util.concurrent.TimeUnit.MILLISECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(filter.tryInit(100_000L, 0.01d)).thenReturn(true);
        when(filter.getExpectedInsertions()).thenReturn(100_000L);
        when(filter.getFalseProbability()).thenReturn(0.01d);
        bloom = new UsernameBloomFilterService(repository, redissonProvider, redis,
                "username:existence:v1", true, "username:bloom:ready", 100_000, 0.01, 2,
                Duration.ofSeconds(10));
    }

    @Test
    void existingDatabaseNamesArePopulatedInBoundedPagesBeforeReady() {
        Username first = username(1L, "Ronit");
        Username second = username(2L, "ronit");
        when(values.get("username:bloom:ready"))
                .thenReturn(null, "username:existence:v1:100000:0.01:2");
        when(repository.findByIdGreaterThanOrderByIdAsc(eq(0L), any(PageRequest.class)))
                .thenReturn(List.of(first, second));
        when(repository.findByIdGreaterThanOrderByIdAsc(eq(2L), any(PageRequest.class)))
                .thenReturn(List.of());

        bloom.initialize();

        assertTrue(bloom.isReady());
        verify(filter).add("Ronit");
        verify(filter).add("ronit");
        verify(values).set("username:bloom:ready", "username:existence:v1:100000:0.01:2");
        verify(repository).findByIdGreaterThanOrderByIdAsc(0L, PageRequest.of(0, 2));
    }

    @Test
    void compatiblePersistedFilterIsReusedWithoutDatabaseScan() {
        when(values.get("username:bloom:ready")).thenReturn("username:existence:v1:100000:0.01:2");
        when(filter.getExpectedInsertions()).thenReturn(100_000L);
        when(filter.getFalseProbability()).thenReturn(0.01d);

        bloom.initialize();

        assertTrue(bloom.isReady());
        verify(filter, never()).delete();
        verify(repository, never()).findByIdGreaterThanOrderByIdAsc(any(), any());
    }

    @Test
    void interruptedPopulationDoesNotWriteReadyMarker() {
        when(values.get("username:bloom:ready")).thenReturn(null);
        when(repository.findByIdGreaterThanOrderByIdAsc(eq(0L), any(PageRequest.class)))
                .thenThrow(new IllegalStateException("database read interrupted"));

        bloom.initialize();

        assertFalse(bloom.isReady());
        verify(values, never()).set(eq("username:bloom:ready"), any(String.class));
    }

    @Test
    void disabledModeDoesNotContactRedisOrMysqlForInitialization() {
        UsernameBloomFilterService disabled = new UsernameBloomFilterService(repository, redissonProvider, redis,
                "username:existence:v1", false, "username:bloom:ready", 100_000, 0.01, 2,
                Duration.ofSeconds(10));

        disabled.initialize();

        assertFalse(disabled.isReady());
        verify(redissonProvider, never()).getObject();
        verifyNoInteractions(repository);
    }

    private Username username(Long id, String name) {
        Username username = mock(Username.class);
        when(username.getId()).thenReturn(id);
        when(username.getUsername()).thenReturn(name);
        return username;
    }
}
