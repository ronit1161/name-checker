package com.usernamechecker.service;

import com.usernamechecker.repository.UsernameRepository;
import com.usernamechecker.validation.UsernameNormalizer;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Loads the database snapshot before making the Bloom filter available to requests. */
@Component
public class UsernameBloomFilterInitializer {
    private static final Logger logger = LoggerFactory.getLogger(UsernameBloomFilterInitializer.class);

    private final UsernameRepository repository;
    private final UsernameNormalizer normalizer;
    private final UsernameBloomFilter bloomFilter;
    private final boolean enabled;
    private final int batchSize;

    public UsernameBloomFilterInitializer(
            UsernameRepository repository,
            UsernameNormalizer normalizer,
            UsernameBloomFilter bloomFilter,
            @Value("${app.bloom-filter.enabled:true}") boolean enabled,
            @Value("${app.bloom-filter.initialization-batch-size:1000}") int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("Bloom filter initialization batch size must be positive");
        }
        this.repository = repository;
        this.normalizer = normalizer;
        this.bloomFilter = bloomFilter;
        this.enabled = enabled;
        this.batchSize = batchSize;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional(readOnly = true)
    public void initialize() {
        if (!enabled) {
            logger.info("Bloom filter is disabled; availability checks will use MySQL");
            return;
        }

        long afterId = 0L;
        try {
            while (true) {
                List<UsernameRepository.BloomEntry> entries = repository.findBloomEntriesAfterId(
                        afterId, PageRequest.of(0, batchSize));
                if (entries.isEmpty()) {
                    break;
                }
                for (UsernameRepository.BloomEntry entry : entries) {
                    bloomFilter.add(normalizer.normalize(entry.getUsername()));
                    afterId = entry.getId();
                }
                if (entries.size() < batchSize) {
                    break;
                }
            }
            bloomFilter.markReady();
            logger.info("Bloom filter initialized from MySQL through username id {}", afterId);
        } catch (RuntimeException exception) {
            logger.error("Bloom filter initialization failed; availability checks will use MySQL", exception);
        }
    }
}
