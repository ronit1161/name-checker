package com.usernamechecker.service;

import com.usernamechecker.dto.UsernameCheckResponse;
import com.usernamechecker.repository.UsernameRepository;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UsernameService {
    private static final Logger logger = LoggerFactory.getLogger(UsernameService.class);
    private static final boolean AUTHORITATIVE_BLOOM_NEGATIVES_SAFE = false;
    private final UsernameRepository usernameRepository;
    private final UsernameCacheService cacheService;
    private final UsernameBloomFilterService bloomFilterService;
    private final AvailabilityMetrics metrics;
    private final boolean authoritativeBloomNegativesRequested;
    private final boolean cacheEnabled;

    public UsernameService(
            UsernameRepository usernameRepository,
            UsernameCacheService cacheService,
            UsernameBloomFilterService bloomFilterService,
            AvailabilityMetrics metrics,
            @Value("${app.bloom.authoritative-negatives-enabled:false}") boolean authoritativeBloomNegativesEnabled,
            @Value("${app.redis.cache-enabled:true}") boolean cacheEnabled) {
        this.usernameRepository = usernameRepository;
        this.cacheService = cacheService;
        this.bloomFilterService = bloomFilterService;
        this.metrics = metrics;
        this.authoritativeBloomNegativesRequested = authoritativeBloomNegativesEnabled;
        if (authoritativeBloomNegativesEnabled) {
            logger.warn("Bloom negative optimization was requested but remains disabled: no synchronized username write path exists");
        }
        this.cacheEnabled = cacheEnabled;
    }

    @Transactional(readOnly = true)
    public UsernameCheckResponse checkAvailability(String username) {
        long startNanos = System.nanoTime();
        metrics.requests.increment();
        try {
            long mysqlElapsedNanos = 0;
            Optional<Boolean> cached = cacheEnabled ? cacheService.getCachedAvailability(username) : Optional.empty();
            boolean available;
            if (cached.isPresent()) {
                available = cached.get();
            } else {
                boolean definitelyAbsent = false;
                boolean bloomMayContain = false;
                if (bloomFilterService.isReady()) {
                    try {
                        bloomMayContain = bloomFilterService.mightContain(username);
                        if (bloomMayContain) {
                            metrics.bloomPositive.increment();
                        } else {
                            metrics.bloomNegative.increment();
                            definitelyAbsent = authoritativeBloomNegativesRequested
                                    && AUTHORITATIVE_BLOOM_NEGATIVES_SAFE;
                        }
                    } catch (RuntimeException exception) {
                        // An unavailable filter is never evidence that the username is absent.
                        metrics.redisErrors.increment();
                    }
                }
                if (definitelyAbsent) {
                    available = true;
                } else {
                    long lookupStarted = System.nanoTime();
                    metrics.mysqlQueries.increment();
                    boolean taken = usernameRepository.existsByUsername(username);
                    mysqlElapsedNanos = System.nanoTime() - lookupStarted;
                    metrics.mysqlNanos.add(mysqlElapsedNanos);
                    if (bloomMayContain && !taken) metrics.bloomFalsePositive.increment();
                    available = !taken;
                }
                if (cacheEnabled) cacheService.cacheAvailability(username, available);
            }
            return new UsernameCheckResponse(
                    username,
                    available,
                    available ? "Username is available" : "Username is already taken",
                    Math.round(mysqlElapsedNanos / 1_000_000.0 * 100.0) / 100.0);
        } finally {
            metrics.responseNanos.add(System.nanoTime() - startNanos);
        }
    }
}
