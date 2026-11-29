package com.usernamechecker.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.usernamechecker.dto.UsernameCheckResponse;
import com.usernamechecker.repository.UsernameRepository;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mockito;

class UsernameServiceTest {
    private UsernameRepository usernameRepository = mock(UsernameRepository.class);
    private UsernameCacheService cacheService = mock(UsernameCacheService.class);
    private UsernameBloomFilterService bloom = mock(UsernameBloomFilterService.class);
    private AvailabilityMetrics metrics = new AvailabilityMetrics();
    private UsernameService usernameService;

    @BeforeEach
    void setUp() {
        Mockito.reset(usernameRepository, cacheService, bloom);
        usernameService = new UsernameService(usernameRepository, cacheService, bloom, metrics, false, true);
        when(cacheService.getCachedAvailability(Mockito.anyString())).thenReturn(Optional.empty());
    }

    @Test
    void existingUsernameIsUnavailable() {
        when(usernameRepository.existsByUsername("ronit")).thenReturn(true);

        UsernameCheckResponse response = usernameService.checkAvailability("ronit");

        assertFalse(response.available());
        assertEquals("Username is already taken", response.message());
        assertTrue(response.responseTimeMs() >= 0);
        verify(usernameRepository).existsByUsername("ronit");
        verify(cacheService).cacheAvailability("ronit", false);
    }

    @Test
    void missingUsernameIsAvailable() {
        when(usernameRepository.existsByUsername("ronit123")).thenReturn(false);

        UsernameCheckResponse response = usernameService.checkAvailability("ronit123");

        assertTrue(response.available());
        assertEquals("Username is available", response.message());
        verify(usernameRepository).existsByUsername("ronit123");
        verify(cacheService).cacheAvailability("ronit123", true);
    }

    @Test
    void preservesCaseWhenCheckingRepository() {
        when(usernameRepository.existsByUsername("Ronit")).thenReturn(true);
        when(usernameRepository.existsByUsername("ronit")).thenReturn(false);

        assertFalse(usernameService.checkAvailability("Ronit").available());
        assertTrue(usernameService.checkAvailability("ronit").available());

        verify(usernameRepository).existsByUsername("Ronit");
        verify(usernameRepository).existsByUsername("ronit");
    }

    @Test
    void cacheHitSkipsBloomAndMysql() {
        when(cacheService.getCachedAvailability("ronit")).thenReturn(Optional.of(false));

        assertFalse(usernameService.checkAvailability("ronit").available());

        verifyNoInteractions(usernameRepository, bloom);
        verify(cacheService, never()).cacheAvailability(Mockito.anyString(), Mockito.anyBoolean());
    }

    @Test
    void safeBloomNegativeIsMeasuredButStillCheckedAgainstMysql() {
        when(bloom.isReady()).thenReturn(true);
        when(bloom.mightContain("ronit123")).thenReturn(false);
        when(usernameRepository.existsByUsername("ronit123")).thenReturn(false);

        assertTrue(usernameService.checkAvailability("ronit123").available());

        verify(bloom).mightContain("ronit123");
        verify(usernameRepository).existsByUsername("ronit123");
    }

    @Test
    void requestedBloomNegativeOptimizationRemainsDisabledWithoutWriteSynchronization() {
        usernameService = new UsernameService(usernameRepository, cacheService, bloom, metrics, true, true);
        when(bloom.isReady()).thenReturn(true);
        when(bloom.mightContain("missing")).thenReturn(false);

        when(usernameRepository.existsByUsername("missing")).thenReturn(false);

        assertTrue(usernameService.checkAvailability("missing").available());

        verify(bloom).mightContain("missing");
        verify(usernameRepository).existsByUsername("missing");
    }

    @Test
    void bloomPositiveAlwaysVerifiesAgainstMysql() {
        usernameService = new UsernameService(usernameRepository, cacheService, bloom, metrics, true, true);
        when(bloom.isReady()).thenReturn(true);
        when(bloom.mightContain("ronit")).thenReturn(true);
        when(usernameRepository.existsByUsername("ronit")).thenReturn(true);

        assertFalse(usernameService.checkAvailability("ronit").available());

        verify(usernameRepository).existsByUsername("ronit");
    }

    @Test
    void bloomFalsePositiveIsCountedAfterMysqlVerification() {
        when(bloom.isReady()).thenReturn(true);
        when(bloom.mightContain("missing")).thenReturn(true);
        when(usernameRepository.existsByUsername("missing")).thenReturn(false);

        assertTrue(usernameService.checkAvailability("missing").available());

        assertEquals(1L, metrics.bloomFalsePositive.sum());
        verify(usernameRepository).existsByUsername("missing");
    }

    @Test
    void bloomFailureFallsBackToMysql() {
        usernameService = new UsernameService(usernameRepository, cacheService, bloom, metrics, true, true);
        when(bloom.isReady()).thenReturn(true);
        when(bloom.mightContain("ronit")).thenThrow(new IllegalStateException("Redis unavailable"));
        when(usernameRepository.existsByUsername("ronit")).thenReturn(true);

        assertFalse(usernameService.checkAvailability("ronit").available());

        verify(usernameRepository).existsByUsername("ronit");
    }
}
