package com.usernamechecker.service;

public record UsernameAvailabilityResult(
        boolean available,
        LookupSource source,
        CacheStatus cacheStatus,
        BloomStatus bloomStatus,
        boolean databaseQueried,
        double lookupDurationMs) {

    public UsernameAvailabilityResult(boolean available) {
        this(available, LookupSource.DATABASE, CacheStatus.UNKNOWN, BloomStatus.UNKNOWN, true, 0.0);
    }

    public enum LookupSource {
        CACHE,
        BLOOM_FILTER,
        DATABASE
    }

    public enum CacheStatus {
        HIT,
        MISS,
        UNAVAILABLE,
        UNKNOWN
    }

    public enum BloomStatus {
        NOT_CHECKED,
        NOT_READY,
        DEFINITELY_ABSENT,
        POSSIBLY_PRESENT,
        UNAVAILABLE,
        UNKNOWN
    }
}
