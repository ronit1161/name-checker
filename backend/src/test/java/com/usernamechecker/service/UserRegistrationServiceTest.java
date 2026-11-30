package com.usernamechecker.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.usernamechecker.entity.Username;
import com.usernamechecker.exception.UsernameAlreadyRegisteredException;
import com.usernamechecker.repository.UsernameRepository;
import com.usernamechecker.validation.UsernameNormalizer;
import com.usernamechecker.validation.UsernameValidationException;
import com.usernamechecker.validation.UsernameValidator;
import java.sql.SQLIntegrityConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class UserRegistrationServiceTest {
    private final UsernameRepository repository = mock(UsernameRepository.class);
    private final UsernameNormalizer normalizer = new UsernameNormalizer(new UsernameValidator());
    private final UsernameAvailabilityCache cache = mock(UsernameAvailabilityCache.class);
    private final UsernameBloomFilter bloomFilter = mock(UsernameBloomFilter.class);
    private final UserRegistrationService service = new UserRegistrationService(repository, normalizer, cache, bloomFilter);

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void savesLowercaseUsernameAndUpdatesFastLookupsAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();

        service.register("Rohan123");

        var saved = org.mockito.ArgumentCaptor.forClass(Username.class);
        verify(repository).saveAndFlush(saved.capture());
        org.junit.jupiter.api.Assertions.assertEquals("rohan123", saved.getValue().getUsername());
        verifyNoInteractions(cache, bloomFilter);

        TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCommit());

        verify(bloomFilter).add("rohan123");
        verify(cache).invalidate("rohan123");
    }

    @Test
    void convertsUniqueConstraintViolationToDuplicateRegistration() {
        when(repository.saveAndFlush(any(Username.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "duplicate key", new SQLIntegrityConstraintViolationException("duplicate key", "23000", 1062)));

        assertThrows(UsernameAlreadyRegisteredException.class, () -> service.register("ROHAN123"));

        verifyNoInteractions(cache, bloomFilter);
    }

    @Test
    void invalidInputIsRejectedBeforePersistenceOrFastLookupUpdates() {
        assertThrows(UsernameValidationException.class, () -> service.register("abc"));
        assertThrows(UsernameValidationException.class, () -> service.register(null));

        verifyNoInteractions(repository, cache, bloomFilter);
    }

    @Test
    void updatesFastLookupsImmediatelyWhenNoTransactionSynchronizationIsActive() {
        service.register("test1234");

        verify(bloomFilter).add("test1234");
        verify(cache).invalidate("test1234");
        verify(repository, never()).existsByUsername(any());
    }
}
