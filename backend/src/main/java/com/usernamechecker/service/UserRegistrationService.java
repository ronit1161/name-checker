package com.usernamechecker.service;

import com.usernamechecker.entity.Username;
import com.usernamechecker.exception.UsernameAlreadyRegisteredException;
import com.usernamechecker.repository.UsernameRepository;
import com.usernamechecker.validation.UsernameNormalizer;
import java.sql.SQLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class UserRegistrationService {
    private static final Logger logger = LoggerFactory.getLogger(UserRegistrationService.class);

    private final UsernameRepository usernameRepository;
    private final UsernameNormalizer usernameNormalizer;
    private final UsernameAvailabilityCache availabilityCache;
    private final UsernameBloomFilter bloomFilter;

    public UserRegistrationService(
            UsernameRepository usernameRepository,
            UsernameNormalizer usernameNormalizer,
            UsernameAvailabilityCache availabilityCache,
            UsernameBloomFilter bloomFilter) {
        this.usernameRepository = usernameRepository;
        this.usernameNormalizer = usernameNormalizer;
        this.availabilityCache = availabilityCache;
        this.bloomFilter = bloomFilter;
    }

    @Transactional
    public void register(String username) {
        String normalizedUsername = usernameNormalizer.normalize(username);
        try {
            usernameRepository.saveAndFlush(new Username(normalizedUsername));
        } catch (DuplicateKeyException exception) {
            throw new UsernameAlreadyRegisteredException();
        } catch (DataIntegrityViolationException exception) {
            if (isUsernameUniqueViolation(exception)) {
                // MySQL's unique constraint is the concurrency-safe authority for duplicate detection.
                throw new UsernameAlreadyRegisteredException();
            }
            throw exception;
        }

        updateFastLookupsAfterCommit(normalizedUsername);
    }

    private void updateFastLookupsAfterCommit(String normalizedUsername) {
        Runnable update = () -> {
            try {
                bloomFilter.add(normalizedUsername);
            } catch (RuntimeException exception) {
                bloomFilter.markNotReady();
                logger.error("Could not update Bloom filter after registration; lookups will use MySQL", exception);
            }
            availabilityCache.invalidate(normalizedUsername);
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    update.run();
                }
            });
        } else {
            // Keeps direct service use safe outside a Spring-managed transaction (for example, a unit test).
            update.run();
        }
    }

    private boolean isUsernameUniqueViolation(Throwable exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof SQLException sqlException && sqlException.getErrorCode() == 1062) {
                return true;
            }
            if (cause instanceof org.hibernate.exception.ConstraintViolationException constraintViolation
                    && "uq_usernames_username".equalsIgnoreCase(constraintViolation.getConstraintName())) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }
}
