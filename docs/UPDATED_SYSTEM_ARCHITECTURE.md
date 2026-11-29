# Updated system architecture

```mermaid
flowchart LR
  U[React client] -->|debounced GET| API[Spring MVC API]
  API --> S[UsernameService]
  S -->|exact key, 30 s TTL| R[(Redis String cache)]
  S -->|miss; optional safe negative path| B[Redisson Bloom Filter]
  B -->|possible present or filter disabled| M[(MySQL InnoDB)]
  S -->|definitive MySQL result| R
  I[Startup initializer] -->|ordered bounded ID batches| M
  I -->|add existing names; persist READY marker last| B
```

## Request and failure flow

The unchanged `GET /api/v1/usernames/check?username=...` API validates input, checks the exact-case Redis key, and uses the cached answer when present. Redis errors act as misses. On a cache miss, a READY Bloom Filter may be consulted for metrics. In safe Bloom mode (C1), both possible positives and definite negatives go to the existing indexed MySQL existence query. In optimized mode (C2), negatives would skip MySQL, but this codebase has no write synchronization; `UsernameService` therefore ignores the enable flag and always checks MySQL. An unavailable or incomplete filter is ignored. A required MySQL failure retains the existing generic HTTP 500 behavior.

There is no registration or deletion endpoint in the current project. A future write must add a username to the filter before the transaction commits, respect MySQL's unique constraint, and invalidate the exact cache key after commit. If Bloom is unavailable, a write cannot safely proceed while negative optimization is authoritative. Deletion invalidates cache but does not remove from a standard Bloom Filter; its stale positive is verified in MySQL.

Initialization obtains a Redis lock, verifies a persisted compatibility marker, and otherwise rebuilds via keyset batches. It marks READY after the complete population only. Failure leaves Bloom unavailable for negative decisions. Development-only process counters are available at `/internal/diagnostics` with the `dev` Spring profile; the public availability response exposes no infrastructure details.

The development diagnostics response includes a live Redis ping result, process-local cache and query counters, Bloom configuration, and initialization state. It includes no username values, credentials, or database connection details. It is not registered outside the `dev` profile.
