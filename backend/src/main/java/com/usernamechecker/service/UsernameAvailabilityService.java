package com.usernamechecker.service;

import com.usernamechecker.repository.UsernameRepository;
import com.usernamechecker.validation.UsernameNormalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UsernameAvailabilityService {
    private static final Logger logger = LoggerFactory.getLogger(UsernameAvailabilityService.class);

    private final UsernameRepository usernameRepository;
    private final UsernameNormalizer usernameNormalizer;
    private final UsernameAvailabilityCache availabilityCache;
    private final UsernameBloomFilter bloomFilter;

    public UsernameAvailabilityService(
            UsernameRepository usernameRepository,
            UsernameNormalizer usernameNormalizer,
            UsernameAvailabilityCache availabilityCache,
            UsernameBloomFilter bloomFilter) {
        this.usernameRepository = usernameRepository;
        this.usernameNormalizer = usernameNormalizer;
        this.availabilityCache = availabilityCache;
        this.bloomFilter = bloomFilter;
    }

    @Transactional(readOnly = true)
    public UsernameAvailabilityResult checkAvailability(String username) {
        String normalizedUsername = usernameNormalizer.normalize(username);
        long lookupStartedAt = System.nanoTime();
        var cacheLookup = availabilityCache.lookup(normalizedUsername);
        if (cacheLookup.value().isPresent()) {
            return new UsernameAvailabilityResult(
                    cacheLookup.value().get(),
                    UsernameAvailabilityResult.LookupSource.CACHE,
                    cacheLookup.status(),
                    UsernameAvailabilityResult.BloomStatus.NOT_CHECKED,
                    false,
                    elapsedMillis(lookupStartedAt));
        }

        UsernameAvailabilityResult.BloomStatus bloomStatus = UsernameAvailabilityResult.BloomStatus.NOT_READY;
        if (bloomFilter.isReady()) {
            try {
                if (!bloomFilter.mightContain(normalizedUsername)) {
                    availabilityCache.put(normalizedUsername, true);
                    return new UsernameAvailabilityResult(
                            true,
                            UsernameAvailabilityResult.LookupSource.BLOOM_FILTER,
                            cacheLookup.status(),
                            UsernameAvailabilityResult.BloomStatus.DEFINITELY_ABSENT,
                            false,
                            elapsedMillis(lookupStartedAt));
                }
                bloomStatus = UsernameAvailabilityResult.BloomStatus.POSSIBLY_PRESENT;
            } catch (RuntimeException exception) {
                bloomStatus = UsernameAvailabilityResult.BloomStatus.UNAVAILABLE;
                logger.warn("Bloom filter lookup failed; confirming availability with MySQL", exception);
            }
        }

        boolean available = !usernameRepository.existsByUsername(normalizedUsername);
        availabilityCache.put(normalizedUsername, available);
        return new UsernameAvailabilityResult(
                available,
                UsernameAvailabilityResult.LookupSource.DATABASE,
                cacheLookup.status(),
                bloomStatus,
                true,
                elapsedMillis(lookupStartedAt));
    }

    private double elapsedMillis(long startedAt) {
        return (System.nanoTime() - startedAt) / 1_000_000.0;
    }
}
