package com.usernamechecker.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class UsernameBloomFilterTest {
    @Test
    void reportsInsertedUsernameAsPossiblyPresent() {
        UsernameBloomFilter filter = new UsernameBloomFilter(10_000, 0.001);
        filter.add("rohan123");

        assertThrows(IllegalStateException.class, () -> filter.mightContain("rohan123"));
        filter.markReady();
        assertTrue(filter.mightContain("rohan123"));
    }

    @Test
    void reportsDefiniteNegativeForUninsertedUsername() {
        UsernameBloomFilter filter = new UsernameBloomFilter(10_000, 0.001);
        filter.add("rohan123");
        filter.markReady();

        assertFalse(filter.mightContain("different456"));
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new UsernameBloomFilter(0, 0.01));
        assertThrows(IllegalArgumentException.class, () -> new UsernameBloomFilter(100, 1.0));
    }
}
