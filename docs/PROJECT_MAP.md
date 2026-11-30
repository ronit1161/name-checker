# Username Checker: Project Map

This guide is a quick orientation for developers and coding agents. The root `README.md` contains the full setup guide and API examples; `AGENTS.md` contains repository-specific change rules.

## At a glance

This is a small, single-instance username availability checker with a username-only registration operation. The React application is served separately by Vite during development. Vite forwards `/api/*` to the Spring Boot application. MySQL is authoritative. Redis is an optional availability-result cache, and the Bloom Filter is an in-process optimization rebuilt from MySQL at startup.

```text
Browser
  └─ React + Vite
       └─ debounced /api request
            └─ Spring MVC controller
                 └─ validation + lowercase normalization
                      └─ Redis availability cache
                           ├─ hit → return cached result
                           └─ miss → Bloom Filter
                                ├─ definitely absent → available
                                └─ possible / unavailable / not ready → MySQL
```

A Bloom Filter can return false positives, never use a positive as proof that a name is taken. The database unique constraint—not an availability lookup—is the concurrency-safe registration authority.

## Main flows

### Availability

1. `frontend/src/utils/username.js` provides immediate input feedback. It does not replace backend validation.
2. `frontend/src/hooks/useUsernameAvailability.js` delays valid input (300 ms by default), cancels pending timers and requests, and ignores stale responses.
3. `frontend/src/services/usernameService.js` calls the availability endpoint and reads its diagnostic headers.
4. `UsernameAvailabilityController` delegates to `UsernameAvailabilityService`; the controller preserves the original submitted spelling in response JSON.
5. `UsernameAvailabilityService` validates/normalizes, checks Redis, checks the Bloom Filter on a cache miss, then runs `UsernameRepository.existsByUsername` only when the filter cannot establish a definite negative.
6. Successful lookups are cached. Redis errors are logged and treated as cache misses/unavailable, so MySQL remains authoritative.

The backend emits these lookup diagnostics:

| Header | Meaning |
| --- | --- |
| `X-Username-Availability-Source` | `CACHE`, `BLOOM_FILTER`, or `DATABASE` |
| `X-Username-Cache-Status` | `HIT`, `MISS`, `UNAVAILABLE`, or another result enum value |
| `X-Username-Bloom-Status` | `NOT_CHECKED`, `DEFINITELY_ABSENT`, `POSSIBLY_PRESENT`, `NOT_READY`, `UNAVAILABLE`, etc. |
| `X-Username-Database-Queried` | Whether the request executed the repository existence check |
| `X-Username-Backend-Latency-Ms` | Time measured inside the service lookup |

The frontend's browser round-trip latency includes proxy/network and response parsing. The UI's checks and cache/DB-avoided counters are in-memory for that browser session, not server-wide metrics.

### Registration

1. `UserRegistrationController` accepts the request and delegates to `UserRegistrationService`.
2. The service validates and normalizes, then `saveAndFlush` persists within a transaction.
3. MySQL's unique constraint rejects duplicates, including concurrent attempts; the service maps that violation to the duplicate-registration exception.
4. Only after transaction commit, the service adds the normalized name to the Bloom Filter and invalidates its Redis availability key.
5. These fast-lookup updates are best-effort. The DB write remains the source of truth; a Bloom update failure marks the filter not ready so availability checks fall back to MySQL.

## Backend package responsibilities

| Package | Responsibility |
| --- | --- |
| `controller` | HTTP routes, request binding, response codes and diagnostic headers |
| `dto` | API request/response records; keep persistence entities out of the HTTP contract |
| `service` | Availability and registration orchestration, Redis access, Bloom Filter and initialization |
| `repository` | Spring Data JPA queries; existence checks and batched startup projection |
| `entity` | JPA mapping for the MySQL table |
| `validation` | ASCII username validation and lowercase normalization |
| `exception` | Central REST error mapping and duplicate-name exception |
| `config` | Only framework configuration that cannot be expressed in application properties |

The database migration is `backend/src/main/resources/db/migration/V1__create_usernames_table.sql`. It creates a `usernames` table with an auto-increment id, a unique ASCII/case-insensitive username, a database timestamp, and checks for allowed length/content. It requires MySQL 8.0.16+ for CHECK enforcement. `spring.jpa.hibernate.ddl-auto` is `validate`; Flyway owns schema changes.

## Frontend responsibilities

- `pages/UsernameChecker.jsx`: single-page interface, registration interaction, and Lookup path display.
- `hooks/useUsernameAvailability.js`: debounce, `AbortController` cleanup, stale response guard, local metrics.
- `services/usernameService.js`: HTTP client; keep API paths and diagnostic header names in sync with backend.
- `utils/username.js`: frontend-only validation messages.
- `styles/index.css`: responsive visual design.
- `vite.config.js`: development `/api` proxy. Frontend requests are same-origin relative `/api/...`; Vite uses `VITE_API_BASE_URL` as proxy target.

## Configuration map

Backend configuration lives in `backend/src/main/resources/application.yml`:

- DB: `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`.
- Redis: `REDIS_HOST`, `REDIS_PORT`, `REDIS_CONNECT_TIMEOUT`, `REDIS_TIMEOUT`, `REDIS_CACHE_TTL`.
- Bloom Filter: `BLOOM_FILTER_ENABLED`, `BLOOM_FILTER_EXPECTED_CAPACITY`, `BLOOM_FILTER_FALSE_POSITIVE_PROBABILITY`, `BLOOM_FILTER_INITIALIZATION_BATCH_SIZE`.

Frontend example variables are in `frontend/.env.example`:

- `VITE_API_BASE_URL`: backend target for the development proxy.
- `VITE_DEBOUNCE_DELAY_MS`: delay before checking availability.

Do not commit local secrets or environment-specific `.env.local` files.

## Tests

- Validation: `backend/src/test/java/com/usernamechecker/validation/`.
- Availability and registration service: `backend/src/test/java/com/usernamechecker/service/`.
- Controller MVC tests: `backend/src/test/java/com/usernamechecker/controller/`.
- MySQL integration tests are opt-in with `MYSQL_TEST_URL`, `MYSQL_TEST_USERNAME`, `MYSQL_TEST_PASSWORD`; use a disposable MySQL database.
- Frontend currently has a build script but no automated test script. `npm run build` checks bundling.

## Known design limits to remember

- Bloom Filter state is in memory and rebuilt at startup. Only writes made through this single app instance update it; external DB inserts can make a negative stale. If adding other writers or instances, design reliable synchronization before relying on negatives.
- Redis invalidation after app registration is best effort. If Redis is down, stale keys can persist until TTL expiry.
- The application has no deletion operation; a standard Bloom Filter cannot remove entries.
- Redis and Bloom Filter reduce lookup work but do not guarantee a specific latency or support a claimed user scale without realistic load testing.
- There is no API Gateway, load balancer, auth, or multi-instance coordination in the current plan.
