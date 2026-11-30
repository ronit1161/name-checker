package com.usernamechecker.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.usernamechecker.repository.UsernameRepository;
import com.usernamechecker.validation.UsernameNormalizer;
import com.usernamechecker.validation.UsernameValidationException;
import com.usernamechecker.validation.UsernameValidator;
import java.util.Optional;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

class UsernameAvailabilityServiceTest {
    private final UsernameRepository usernameRepository = mock(UsernameRepository.class);
    private final UsernameAvailabilityCache availabilityCache = mock(UsernameAvailabilityCache.class);
    private final UsernameBloomFilter bloomFilter = mock(UsernameBloomFilter.class);
    private final UsernameNormalizer usernameNormalizer = new UsernameNormalizer(new UsernameValidator());
    private UsernameAvailabilityService service;

    @BeforeEach
    void setUp() {
        service = new UsernameAvailabilityService(
                usernameRepository, usernameNormalizer, availabilityCache, bloomFilter);
        when(availabilityCache.lookup("rohan123")).thenReturn(new UsernameAvailabilityCache.CacheLookup(
                Optional.empty(), UsernameAvailabilityResult.CacheStatus.MISS));
        when(bloomFilter.isReady()).thenReturn(false);
    }

    @Test
    void availableUsernameIsCheckedUsingNormalizedValueAndCached() {
        when(usernameRepository.existsByUsername("rohan123")).thenReturn(false);

        UsernameAvailabilityResult result = service.checkAvailability("Rohan123");

        assertTrue(result.available());
        assertEquals(UsernameAvailabilityResult.LookupSource.DATABASE, result.source());
        assertTrue(result.databaseQueried());
        verify(usernameRepository).existsByUsername("rohan123");
        verify(availabilityCache).put("rohan123", true);
    }

    @Test
    void registeredUsernameIsReportedAndCachedAsTaken() {
        when(usernameRepository.existsByUsername("rohan123")).thenReturn(true);

        UsernameAvailabilityResult result = service.checkAvailability("ROHAN123");

        assertFalse(result.available());
        verify(usernameRepository).existsByUsername("rohan123");
        verify(availabilityCache).put("rohan123", false);
    }

    @Test
    void cacheHitReturnsWithoutBloomOrDatabaseLookup() {
        when(availabilityCache.lookup("rohan123")).thenReturn(new UsernameAvailabilityCache.CacheLookup(
                Optional.of(false), UsernameAvailabilityResult.CacheStatus.HIT));

        UsernameAvailabilityResult result = service.checkAvailability("Rohan123");

        assertFalse(result.available());
        assertEquals(UsernameAvailabilityResult.LookupSource.CACHE, result.source());
        assertEquals(UsernameAvailabilityResult.CacheStatus.HIT, result.cacheStatus());
        assertFalse(result.databaseQueried());

        verifyNoInteractions(usernameRepository, bloomFilter);
        verify(availabilityCache, never()).put("rohan123", false);
    }

    @Test
    void definiteBloomNegativeReturnsAvailableWithoutDatabaseLookup() {
        when(bloomFilter.isReady()).thenReturn(true);
        when(bloomFilter.mightContain("rohan123")).thenReturn(false);

        UsernameAvailabilityResult result = service.checkAvailability("Rohan123");

        assertTrue(result.available());
        assertEquals(UsernameAvailabilityResult.LookupSource.BLOOM_FILTER, result.source());
        assertEquals(UsernameAvailabilityResult.BloomStatus.DEFINITELY_ABSENT, result.bloomStatus());
        assertFalse(result.databaseQueried());

        verify(usernameRepository, never()).existsByUsername("rohan123");
        verify(availabilityCache).put("rohan123", true);
    }

    @Test
    void possibleBloomMatchIsConfirmedByDatabase() {
        when(bloomFilter.isReady()).thenReturn(true);
        when(bloomFilter.mightContain("rohan123")).thenReturn(true);
        when(usernameRepository.existsByUsername("rohan123")).thenReturn(true);

        assertFalse(service.checkAvailability("Rohan123").available());

        verify(usernameRepository).existsByUsername("rohan123");
        verify(availabilityCache).put("rohan123", false);
    }

    @Test
    void unavailableRedisFallsBackToDatabase() {
        StringRedisTemplate unavailableRedis = mock(StringRedisTemplate.class);
        when(unavailableRedis.opsForValue()).thenThrow(new IllegalStateException("redis unavailable"));
        UsernameAvailabilityCache resilientCache =
                new UsernameAvailabilityCache(unavailableRedis, Duration.ofSeconds(30));
        UsernameAvailabilityService fallbackService = new UsernameAvailabilityService(
                usernameRepository, usernameNormalizer, resilientCache, bloomFilter);
        when(usernameRepository.existsByUsername("rohan123")).thenReturn(false);

        assertTrue(fallbackService.checkAvailability("Rohan123").available());

        verify(usernameRepository).existsByUsername("rohan123");
    }

    @Test
    void invalidInputDoesNotReachCacheBloomOrDatabase() {
        assertThrows(UsernameValidationException.class, () -> service.checkAvailability("user@123"));
        assertThrows(UsernameValidationException.class, () -> service.checkAvailability(null));
        assertThrows(UsernameValidationException.class, () -> service.checkAvailability("   "));

        verifyNoInteractions(usernameRepository, availabilityCache, bloomFilter);
    }

    @Test
    void doesNotTrimInputBeforeValidation() {
        assertThrows(UsernameValidationException.class, () -> service.checkAvailability(" Rohan123"));
        verifyNoInteractions(usernameRepository, availabilityCache, bloomFilter);
    }
}
