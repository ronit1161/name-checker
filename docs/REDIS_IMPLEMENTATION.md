# Redis cache implementation

Redis stores short-lived availability answers to avoid repeating the same indexed MySQL lookup. Keys use `username:availability:{username}` exactly as submitted; the validated ASCII username is not case-folded. Values are `AVAILABLE` or `TAKEN` and expire after `app.redis.availability-cache-ttl` (30 seconds by default).

The request path reads Redis first, then runs the Bloom/MySQL path on a miss, and stores that final answer. `UsernameCacheService` catches Redis operation failures, so cache outages bypass the optimization and continue to the safe lookup path. `invalidateUsername` and `clearRelevantCache` are available for a future write workflow. There is currently no username insert/delete API in this project, so no endpoint invokes invalidation today. A future successful insert or delete must invalidate its exact key after commit.

Start local Redis with `docker compose up -d redis`. The Compose service uses Redis 7.4 Alpine, port 6379, AOF persistence, a named data volume, and a health check. Configure `REDIS_HOST`, `REDIS_PORT`, `REDIS_TIMEOUT`, `REDIS_CACHE_TTL`, and `REDIS_CACHE_ENABLED` outside the application.

## Lookup flow

1. Exact Redis key hit: return the cached availability answer.
2. Miss or Redis failure: inspect the Bloom Filter only when configured and ready.
3. A possible Bloom hit is checked in MySQL. A negative result skips MySQL only when the explicit authoritative-negative setting is enabled.
4. Save the final result with the configured TTL. Cache write failure does not change the API result.

Short TTL limits stale answers but does not make a check a reservation. MySQL's unique constraint remains the only uniqueness guarantee.

## Consistency guarantee

The availability cache can be stale for up to its remaining TTL. For example, if a check caches `AVAILABLE` and another process inserts that exact username, a later request can still receive the cached `AVAILABLE` for up to 30 seconds. There is no registration/deletion workflow here, so the application has no write-side event that can invalidate the key. This is bounded staleness, not immediate or millisecond consistency. If all writers are stopped while this read-only application runs, cached answers remain consistent with that static dataset. With external writers, use a write-side invalidation mechanism (and invalidate only after commit); until then retain the short TTL and treat checks as advisory.

## Real Redis verification

`UsernameCacheServiceRedisIntegrationTest` is gated by `REDIS_TEST_URL=redis://host:port`. It uses a real Lettuce connection to verify cache round trips, distinct case keys, TTL expiry, and invalidation. `UsernameAvailabilityRedisMySqlIntegrationTest` additionally requires `DB_TEST_URL` and checks that a repeated request hits Redis without a second application-counted MySQL lookup. The unit suite covers Redis operation exceptions. These Redis-backed tests were skipped because Docker Desktop's daemon is unavailable. Separately, the two MySQL integration tests passed against MySQL 9.6 with Redis unavailable: the service returned the database-backed result while Redis connection failures were logged and bypassed.

For a manual connection-recovery check after starting Docker Desktop, start the app with `SPRING_PROFILES_ACTIVE=dev`, check `/internal/diagnostics`, run `docker restart username-checker-redis`, and poll the diagnostics endpoint until `redisConnected` becomes true. Then make the same valid API request twice and confirm the cache counter increases. This sequence was not run here because the Docker daemon is stopped.
