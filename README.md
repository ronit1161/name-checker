# Username Checker

A small web application that checks whether a username is already registered. The React frontend provides immediate input feedback and debounces requests. The Spring Boot backend validates and normalizes each request, then uses Redis and an in-memory Bloom Filter to reduce MySQL lookups. MySQL remains the authoritative data store.

## Contents

- [Technology](#technology)
- [Architecture and request flow](#architecture-and-request-flow)
- [Username rules](#username-rules)
- [REST API](#rest-api)
- [Repository layout](#repository-layout)
- [Run locally](#run-locally)
- [Configuration](#configuration)
- [Database](#database)
- [Redis cache](#redis-cache)
- [Bloom Filter](#bloom-filter)
- [Tests and builds](#tests-and-builds)
- [Known limitations](#known-limitations)

## Technology

| Area | Technology |
| --- | --- |
| Frontend | React 19, JavaScript, Vite 8 |
| Backend | Java 21, Spring Boot 3.5, Maven |
| HTTP API | Spring MVC REST |
| Persistence | Spring Data JPA, Hibernate, MySQL |
| Schema management | Flyway |
| Cache | Spring Data Redis / `StringRedisTemplate` |
| Fast membership check | Thread-safe in-memory Bloom Filter |

The current application is a single Spring Boot service. There is no API Gateway, load balancer, authentication, or authorization. Registration stores a username only; the application has no password, profile, or login features.

## Architecture and request flow

```mermaid
flowchart LR
    User --> React[React input]
    React -->|valid input after 300 ms debounce| Vite[Vite /api proxy]
    Vite --> API[Spring Boot REST API]
    API --> Validate[Validate and lowercase]
    Validate --> Cache{Redis availability cache}
    Cache -->|hit| Response[Availability response]
    Cache -->|miss| Bloom{Bloom Filter ready?}
    Bloom -->|definitely absent| CacheWrite[Cache available]
    Bloom -->|possibly present or unavailable| MySQL[(MySQL)]
    MySQL --> CacheWrite
    CacheWrite --> Response
```

The frontend retains the input spelling when it displays the result. The backend normalizes a valid username to lowercase for cache and database lookups. A Bloom Filter positive is only a possibility and is always checked in MySQL. Redis failures, Bloom lookup failures, and an unready Bloom Filter fall back to MySQL.

After each request completes, the frontend displays its observed round-trip latency. This is measured from the browser when the request begins until the response body is read, so it includes local network and Vite proxy time as well as backend processing; it is not a server-only timing metric.

The availability JSON body remains `{ "username": "...", "available": true|false }`. Diagnostic headers provide `X-Username-Availability-Source`, `X-Username-Cache-Status`, `X-Username-Bloom-Status`, `X-Username-Database-Queried`, and `X-Username-Backend-Latency-Ms` so the lookup panel can accurately show the backend path and processing time.

## Username rules

Usernames must:

- Be 4–16 characters long.
- Contain ASCII English letters (`A-Z`, `a-z`) and digits (`0-9`) only.
- Contain no spaces, underscores, punctuation, or Unicode letters.
- Be treated case-insensitively.

The frontend repeats these rules for quick feedback, but backend validation is authoritative. Neither side silently trims or rewrites invalid input. The backend converts valid values to lowercase using `Locale.ROOT` before lookup.

## REST API

### Check availability

```http
GET /api/v1/usernames/availability?username=Rohan123
```

Available response (`200 OK`):

```json
{
  "username": "Rohan123",
  "available": true
}
```

Taken response (`200 OK`):

```json
{
  "username": "Rohan123",
  "available": false
}
```

Invalid username response (`400 Bad Request`):

```json
{
  "error": "INVALID_USERNAME",
  "message": "Username must contain 4 to 16 ASCII letters or digits."
}
```

A missing `username` parameter also returns HTTP 400 with error code `MISSING_PARAMETER`. Unexpected backend errors return HTTP 500 with a generic response; internal exception details are logged server-side rather than included in the response.

### Register a username

```http
POST /api/v1/users/register
Content-Type: application/json

{"username":"Rohan123"}
```

Successful registration returns `201 Created` and preserves the submitted casing in the response. The backend stores the normalized lowercase username.

```json
{
  "username": "Rohan123",
  "message": "Username registered successfully"
}
```

A duplicate returns `409 Conflict`:

```json
{
  "message": "Username is already taken"
}
```

Invalid registration input returns HTTP 400 using the `ApiErrorResponse` shape. Registration does not depend on a prior availability check; MySQL's unique constraint safely resolves concurrent attempts.

Example request from a terminal:

```sh
curl --get 'http://localhost:8080/api/v1/usernames/availability' \
  --data-urlencode 'username=Rohan123'
```

## Repository layout

```text
frontend/
  src/
    hooks/useUsernameAvailability.js   # Debounce, cancellation, stale-response protection
    pages/UsernameChecker.jsx           # Main checker UI and status states
    services/usernameService.js         # HTTP API client
    styles/index.css                    # Responsive styling
    utils/username.js                   # Frontend-only input feedback
  .env.example
  package.json
  vite.config.js

backend/
  src/main/java/com/usernamechecker/
    controller/                         # REST endpoint
    dto/                                 # API request/response shapes
    entity/                              # JPA Username entity
    exception/                           # Central REST exception handling
    repository/                          # Spring Data repository and Bloom scan projection
    service/                             # Availability, registration, Redis cache, Bloom Filter
    validation/                          # Validation and normalization
  src/main/resources/
    application.yml                     # Database, Redis, and app settings
    db/migration/V1__create_usernames_table.sql
  src/test/java/com/usernamechecker/    # Unit, MVC, and opt-in MySQL tests
  pom.xml
```

## Run locally

Requirements: Java 21, Maven, Node.js, npm, MySQL 8.0.16 or newer, and optionally Redis. Use a local development database; do not point this application at production data while testing.

### 1. Configure the backend

Set the required database credentials and any non-default service locations in the environment. Example for a local MySQL instance:

```sh
export DB_HOST=localhost
export DB_PORT=3306
export DB_NAME=username_checker
export DB_USERNAME=root
export DB_PASSWORD='your-local-password'
```

Start Spring Boot from the repository root:

```sh
mvn -f backend/pom.xml spring-boot:run
```

The backend listens on port 8080 by default. Flyway applies the migration on startup, and Hibernate validates the schema; Hibernate does not create or alter tables. The database must be compatible with the migration. See [Database](#database).

### 2. Configure and run the frontend

In a second terminal:

```sh
cd frontend
npm install
cp .env.example .env.local
npm run dev
```

Open the URL printed by Vite (normally `http://localhost:5173`). Vite forwards `/api` requests to `VITE_API_BASE_URL`, which defaults to `http://localhost:8080` in the example file. Adjust `VITE_DEBOUNCE_DELAY_MS` to change the pause before a request; it defaults to 300 milliseconds.

The Vite proxy is for local development. A separately hosted frontend needs same-origin `/api` routing or a backend CORS policy for the frontend origin. The backend currently has no CORS configuration.

### 3. Stop local services

Stop the frontend and backend with `Ctrl+C` in their terminals. Stop MySQL and Redis using the same local service manager or process used to start them.

## Configuration

### Backend environment variables

| Variable | Default | Purpose |
| --- | --- | --- |
| `DB_HOST` | `localhost` | MySQL host |
| `DB_PORT` | `3306` | MySQL port |
| `DB_NAME` | `username_checker` | Database name |
| `DB_USERNAME` | Required | MySQL username |
| `DB_PASSWORD` | Required | MySQL password |
| `REDIS_HOST` | `localhost` | Redis host |
| `REDIS_PORT` | `6379` | Redis port |
| `REDIS_CONNECT_TIMEOUT` | `1s` | Redis connection timeout |
| `REDIS_TIMEOUT` | `1s` | Redis command timeout |
| `REDIS_CACHE_TTL` | `30s` | Availability cache entry lifetime |
| `BLOOM_FILTER_ENABLED` | `true` | Enable startup Bloom Filter use |
| `BLOOM_FILTER_EXPECTED_CAPACITY` | `1000000` | Expected number of usernames |
| `BLOOM_FILTER_FALSE_POSITIVE_PROBABILITY` | `0.01` | Target false-positive probability |
| `BLOOM_FILTER_INITIALIZATION_BATCH_SIZE` | `1000` | Rows loaded per keyset batch |

### Frontend environment variables

| Variable | Default in `.env.example` | Purpose |
| --- | --- | --- |
| `VITE_API_BASE_URL` | `http://localhost:8080` | Target for Vite's local `/api` proxy |
| `VITE_DEBOUNCE_DELAY_MS` | `300` | Delay before an availability request |

Do not commit `.env.local` or credentials. The repository `.gitignore` excludes local environment files.

## Database

MySQL is the source of truth. Flyway migration `V1__create_usernames_table.sql` creates `usernames` with:

- `id`: auto-increment `BIGINT` primary key.
- `username`: `VARCHAR(16)`, ASCII character set, `ascii_general_ci` collation, `NOT NULL`, unique, and constrained to 4–16 ASCII alphanumeric characters.
- `created_at`: database-generated timestamp.

The migration uses `CHECK` constraints and requires MySQL 8.0.16 or newer for those constraints to be enforced. The unique database constraint protects against duplicate usernames independently of application logic.

Use the standard Flyway-managed schema for normal development. If a local database predates this migration or has a different table definition, do not bypass schema checks against valuable data; use a disposable database and resolve the schema mismatch first.

## Redis cache

`UsernameAvailabilityCache` stores normalized username results under keys with prefix `username:availability:v1:`. Values are `AVAILABLE` or `TAKEN`, and both expire after the configured TTL. Invalid usernames are rejected before the cache is consulted. Redis read/write/invalidation failures are logged and treated as best-effort failures; availability checking continues without Redis.

After a successful registration transaction commits, the normalized username is added to the Bloom Filter and its Redis availability key is invalidated. Redis invalidation is best-effort if Redis is unavailable; in that case an old cached result may remain until its TTL expires.

## Bloom Filter

The Bloom Filter is an in-memory, thread-safe structure in the single Spring Boot instance. Its bit count and hash count are derived from the expected capacity and configured false-positive probability. SHA-256-derived double hashing selects bits; atomic bit updates support concurrent reads and writes.

At application startup, `UsernameBloomFilterInitializer` loads username/id projections from MySQL in keyset batches and normalizes each username. The filter is marked ready only after the full scan succeeds. Until then, or if initialization fails, availability checks go directly to MySQL. A definite negative skips MySQL; a possible match is always confirmed there.

The filter is a snapshot, not a persistent or distributed index. The registration service updates it after a successful database commit. Writes made outside the application after startup can cause false negatives unless the filter is refreshed. Deleting usernames is not supported; Bloom Filters do not support removing individual entries.

## Tests and builds

Frontend production build:

```sh
cd frontend
npm run build
```

There is currently no frontend automated test script. Frontend validation and API request handling are in separate utility/service modules to keep them straightforward to test.

Backend tests and verification:

```sh
mvn -f backend/pom.xml verify
```

Controller and service unit tests do not require MySQL. The repository and full API MySQL integration tests are opt-in through `MYSQL_TEST_URL`, `MYSQL_TEST_USERNAME`, and `MYSQL_TEST_PASSWORD`; point these at a disposable database with the Flyway schema. Do not use production credentials for tests.

## Known limitations

- Registration accepts a username only; there are no passwords, profiles, or login features.
- Availability caching is bounded by TTL. Database changes made outside this application can make cached results stale until expiry.
- Bloom Filter negatives depend on a complete, current startup snapshot. External insertions after startup are not synchronized.
- Redis is optional for availability, but Bloom Filter performance and cache performance depend on the local services being reachable and the filter initializing successfully.
- The backend has no CORS policy. Local development uses the Vite proxy; a separate production frontend requires same-origin routing or a deliberate CORS configuration.
- The application has no API Gateway or load balancer and is intended to run as one Spring Boot instance.

## Current workspace run note

The currently running local instance is using an existing database whose schema and sample data predate the current migration. For this session only, Flyway and Hibernate schema validation were disabled to avoid modifying that database. Bloom initialization encountered a legacy username that violates the present ASCII validation rules and left the filter unready, so checks use MySQL. Redis is not running, so cache operations fall back. These temporary settings are not the recommended setup for a fresh local environment; use a disposable database created from the current Flyway migration and start Redis to exercise the full flow.
