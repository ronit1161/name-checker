package com.usernamechecker.service;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.atomic.AtomicLongArray;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Thread-safe, in-memory Bloom filter for normalized usernames. */
@Component
public class UsernameBloomFilter {
    private final AtomicLongArray words;
    private final long bitCount;
    private final int hashCount;
    private volatile boolean ready;

    public UsernameBloomFilter(
            @Value("${app.bloom-filter.expected-capacity:1000000}") int expectedCapacity,
            @Value("${app.bloom-filter.false-positive-probability:0.01}") double falsePositiveProbability) {
        if (expectedCapacity < 1) {
            throw new IllegalArgumentException("Bloom filter capacity must be positive");
        }
        if (!(falsePositiveProbability > 0.0 && falsePositiveProbability < 1.0)) {
            throw new IllegalArgumentException("Bloom filter false-positive probability must be between 0 and 1");
        }

        double calculatedBits = -expectedCapacity * Math.log(falsePositiveProbability)
                / (Math.log(2.0) * Math.log(2.0));
        if (!Double.isFinite(calculatedBits) || calculatedBits > (long) Integer.MAX_VALUE * Long.SIZE) {
            throw new IllegalArgumentException("Bloom filter configuration requires too much memory");
        }
        this.bitCount = Math.max(64L, (long) Math.ceil(calculatedBits));
        long wordCount = (bitCount + Long.SIZE - 1) / Long.SIZE;
        this.words = new AtomicLongArray(Math.toIntExact(wordCount));
        this.hashCount = Math.max(1, (int) Math.round((double) bitCount / expectedCapacity * Math.log(2.0)));
    }

    public void add(String normalizedUsername) {
        long[] hashes = hashes(normalizedUsername);
        for (int i = 0; i < hashCount; i++) {
            long bit = index(hashes[0], hashes[1], i);
            int wordIndex = (int) (bit / Long.SIZE);
            long mask = 1L << (bit % Long.SIZE);
            words.getAndUpdate(wordIndex, current -> current | mask);
        }
    }

    public boolean mightContain(String normalizedUsername) {
        if (!ready) {
            throw new IllegalStateException("Bloom filter is not ready");
        }
        long[] hashes = hashes(normalizedUsername);
        for (int i = 0; i < hashCount; i++) {
            long bit = index(hashes[0], hashes[1], i);
            int wordIndex = (int) (bit / Long.SIZE);
            long mask = 1L << (bit % Long.SIZE);
            if ((words.get(wordIndex) & mask) == 0) {
                return false;
            }
        }
        return true;
    }

    public boolean isReady() {
        return ready;
    }

    public void markReady() {
        ready = true;
    }

    public void markNotReady() {
        ready = false;
    }

    private long index(long firstHash, long secondHash, int iteration) {
        long combined = firstHash + iteration * secondHash;
        return Long.remainderUnsigned(combined, bitCount);
    }

    private long[] hashes(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            ByteBuffer buffer = ByteBuffer.wrap(digest);
            long first = buffer.getLong();
            long second = buffer.getLong() | 1L;
            return new long[] {first, second};
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
