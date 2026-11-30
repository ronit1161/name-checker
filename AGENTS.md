# Repository Guide for Coding Agents

Read this file before making changes. This repository is an existing application; extend its current design instead of generating a replacement project.

## Source of truth

- Runtime behavior is defined by source code and configuration. If documentation disagrees, verify the code and update documentation when changing behavior.
- `README.md` explains setup, API contracts, configuration, and known limitations. `docs/PROJECT_MAP.md` is the short code-oriented orientation map.
- Check `git status --short` before editing. Preserve all existing user changes; do not reset, clean, or overwrite unrelated files.
- Keep changes scoped to the requested task. Do not introduce infrastructure, dependencies, endpoints, or architectural components without a request.

## Architecture decisions

- Frontend: React + JavaScript + Vite.
- Backend: Java 21 + Spring Boot 3.x + Maven REST API.
- Database: MySQL is the source of truth; schema is managed by Flyway.
- Availability lookup: normalized username → Redis cache → in-memory Bloom Filter → MySQL when necessary.
- Redis is best effort. A Redis failure must not change the authoritative availability answer.
- A Bloom Filter negative may answer “available”; a positive is only a possibility and must be confirmed in MySQL. If the filter is disabled, unready, or errors, query MySQL.
- Registration is authoritative at the MySQL unique constraint. After commit, add the username to the Bloom Filter and invalidate the corresponding Redis key.
- The deployment target is one Spring Boot instance. There is no API Gateway, load balancer, authentication, or authorization in the current application.
- Do not claim production-scale capacity from the local demo or from Bloom Filter complexity alone.

## Project map

- `frontend/src/pages/UsernameChecker.jsx`: single-screen availability and username registration UI.
- `frontend/src/hooks/useUsernameAvailability.js`: debounce timer, request cancellation, stale-response protection, and browser-side metrics.
- `frontend/src/services/usernameService.js`: availability and registration HTTP calls; reads diagnostic response headers.
- `frontend/src/utils/username.js`: UX-only username format feedback. Backend validation remains authoritative.
- `frontend/vite.config.js`: local `/api` proxy to the configured backend URL.
- `backend/src/main/java/com/usernamechecker/UsernameCheckerApplication.java`: Spring Boot entry point.
- `backend/src/main/java/com/usernamechecker/controller/`: REST endpoints and HTTP response headers.
- `backend/src/main/java/com/usernamechecker/service/UsernameAvailabilityService.java`: availability lookup orchestration.
- `backend/src/main/java/com/usernamechecker/service/UsernameAvailabilityCache.java`: Redis key/value/TTL and best-effort cache operations.
- `backend/src/main/java/com/usernamechecker/service/UsernameBloomFilter.java`: thread-safe in-memory Bloom Filter implementation.
- `backend/src/main/java/com/usernamechecker/service/UsernameBloomFilterInitializer.java`: startup DB scan that populates the filter.
- `backend/src/main/java/com/usernamechecker/service/UserRegistrationService.java`: transactional registration and after-commit fast-lookup updates.
- `backend/src/main/java/com/usernamechecker/validation/`: reusable backend validation, normalization, and validation exception.
- `backend/src/main/java/com/usernamechecker/repository/UsernameRepository.java`: JPA operations, existence query, and Bloom initialization projection.
- `backend/src/main/java/com/usernamechecker/entity/Username.java`: JPA mapping for the `usernames` table.
- `backend/src/main/resources/application.yml`: environment-based database, Redis, and Bloom Filter configuration.
- `backend/src/main/resources/db/migration/`: Flyway schema migrations. Do not rewrite an applied migration.
- `backend/src/test/java/com/usernamechecker/`: unit, controller, and opt-in MySQL integration tests.

## Contracts and invariants

- Valid usernames are 4–16 ASCII letters or digits, case-insensitive, and stored/looked up lowercase using `Locale.ROOT`. Never trim or silently repair invalid input.
- Availability: `GET /api/v1/usernames/availability?username=...`; success JSON preserves the submitted spelling and returns `available`.
- Registration: `POST /api/v1/users/register` with `{"username":"..."}`; returns 201 on success, 409 on duplicate, 400 on invalid input.
- The availability response also carries `X-Username-Availability-Source`, `X-Username-Cache-Status`, `X-Username-Bloom-Status`, `X-Username-Database-Queried`, and `X-Username-Backend-Latency-Ms`. Keep the JSON contract stable unless a task explicitly changes it.
- MySQL enforces uniqueness and username constraints independently of application checks. Never implement registration as “check first, then insert” without relying on the unique constraint.
- Redis cache keys use the prefix `username:availability:v1:` and normalized usernames; TTL is configurable.
- The Bloom Filter is process-local and rebuilt from MySQL at startup. An external database write after startup can make it stale; no deletion support is implemented. Preserve fallback-to-MySQL behavior.
- The browser latency includes browser/proxy/network and response parsing time; the backend diagnostic latency is separate.

## Local development and checks

- Frontend: `cd frontend && npm run dev`; production bundle: `cd frontend && npm run build`.
- Backend: provide `DB_USERNAME` and `DB_PASSWORD` (plus optional `DB_HOST`, `DB_PORT`, `DB_NAME`) and run `mvn -f backend/pom.xml spring-boot:run`.
- MySQL migration requires MySQL 8.0.16+ because the schema relies on enforced CHECK constraints. Use a disposable local database for tests and development.
- Redis defaults to localhost:6379. Redis is optional for correctness, but needed to exercise the cache-hit path.
- Backend unit/controller suite: `mvn -f backend/pom.xml test`; offline check when dependencies are already cached: `mvn -o -f backend/pom.xml verify`.
- MySQL integration tests are opt-in through `MYSQL_TEST_URL`, `MYSQL_TEST_USERNAME`, and `MYSQL_TEST_PASSWORD`. Do not point tests at production or valuable data.
- Do not install/upgrade dependencies, start/stop services, modify database contents, or run destructive commands unless the user’s request authorizes it.
- The root README's “Current workspace run note” may describe a temporary session and can become stale. Verify live process and database state before relying on it.

## Change workflow

1. Inspect the relevant implementation, tests, configuration, and Git status.
2. Trace callers and response/data contracts before changing behavior.
3. Make the smallest complete change and add focused tests when appropriate.
4. Run only checks that are relevant and authorized; report what was not run and why.
5. Update `README.md` or `docs/PROJECT_MAP.md` when behavior, setup, or architecture changes.
