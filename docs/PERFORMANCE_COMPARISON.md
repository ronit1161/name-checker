# Performance comparison

The benchmark harness supports MySQL-only (A), MySQL+Redis (B), and MySQL+Redis+Bloom safe mode (C1) using labels `mysql-only`, `mysql-redis`, and `mysql-redis-bloom-safe` (the legacy `mysql-redis-bloom` label also means safe mode). It has repeated-existing, repeated-unavailable, unique-unavailable, and mixed workloads at concurrency 1, 10, 25, 50, and 100. Warm-up requests establish one persistent HTTP connection per worker before counters are sampled. Every mode uses the same seeded benchmark database and the same request patterns. It reports request/error counts, throughput, client HTTP latency percentiles, backend repository-call timing, MySQL statement deltas from Performance Schema when available, process-local cache/Bloom counter deltas with the dev profile, and Redis `used_memory` before/after where `redis-cli` can reach Redis. Full frontend-to-backend latency is not measured; the client HTTP metric is a direct local API request, while `responseTimeMs` measures the repository lookup only. CPU percentage is emitted as unavailable by the current standard-library harness.

## Measurements

No A, B, or C1 measurements have been run in this environment. C2 (authoritative Bloom negatives) is **NOT RUN** because correctness cannot be guaranteed without synchronizing all MySQL writers; the backend now enforces this restriction even if the configuration flag is set. The committed `performance-baseline-500.json` is an older 500-row MySQL-only local smoke baseline and is not a like-for-like comparison; it is not evidence of capacity for large datasets.

| Mode | Requests | MySQL existence statements | Cache hit ratio | Bloom negatives | Latency / throughput |
| --- | ---: | ---: | ---: | ---: | --- |
| A: MySQL only | NOT RUN | NOT RUN | n/a | n/a | NOT RUN |
| B: MySQL + Redis | NOT RUN | NOT RUN | NOT RUN | n/a | NOT RUN |
| C1: MySQL + Redis + Bloom safe | NOT RUN | NOT RUN | NOT RUN | NOT RUN | NOT RUN |
| C2: Bloom authoritative negatives | NOT RUN (unsafe) | NOT RUN | NOT RUN | NOT RUN | NOT RUN |

Docker client is installed, but Docker Desktop's daemon at `unix:///Users/naveen/.docker/run/docker.sock` is not running. Therefore the Redis service was not started and none of these modes were measurable here. No MySQL database or volume was removed.

## Verification environment

| Item | Observed value |
| --- | --- |
| Machine / OS | Apple Silicon MacBook Air, Darwin 27.0.0, arm64 |
| Logical CPUs / memory | 8 logical CPUs / 8 GiB (reported by the local MySQL server); exact CPU model could not be read in the sandbox |
| Java | 21.0.9 LTS |
| MySQL | 9.6.0, local server on port 13316 |
| Redis target | Compose image `redis:7.4-alpine`, AOF everysec, `noeviction`; no Redis server was reachable |
| Dataset / duration | No new benchmark run; legacy committed baseline has 500 rows and is not comparable |

Because no Redis server was available, request counts, latency percentiles, cache ratios, MySQL query reductions, Bloom observations, CPU measurements, memory deltas, and benchmark durations for A/B/C1 are all unavailable. The benchmark tool records these when run; CPU percentage is currently reported as null.

Use a disposable benchmark database and Redis service. For each mode, restart the backend with identical benchmark DB/data and Redis state policy, then run:

```sh
python3 database/benchmark.py --rows 500 --database username_checker_benchmark \
  --base-url http://localhost:8080 --requests 100 --concurrency 1 10 25 50 100 \
  --skip-seed --configuration mysql-only --output /tmp/mysql-only.json
```

For A use `REDIS_CACHE_ENABLED=false` and `BLOOM_ENABLED=false`; for B enable cache and use `BLOOM_ENABLED=false`; for C1 enable cache and Bloom but keep authoritative negatives disabled. Activate `SPRING_PROFILES_ACTIVE=dev` to expose local diagnostics. `--configuration` is a label and does not alter server settings. C2 has no runnable setting while writes are unsynchronized. MySQL `statement_count` is collected independently from application counters through Performance Schema. Compare client HTTP percentiles separately from repository/DB timing. Missing Performance Schema, diagnostics, or Redis memory data is represented as unavailable (`null`).
