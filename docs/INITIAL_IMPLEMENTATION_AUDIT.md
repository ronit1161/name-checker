# Initial Implementation Audit

> Historical audit of the initial scaffold before automated testing and final benchmark work. The test status and performance baseline below describe that initial audit date; see [FINAL_IMPLEMENTATION_REPORT.md](FINAL_IMPLEMENTATION_REPORT.md) for the completed test suite and latest benchmark.

**Audit date:** 2026-11-28  
**Overall status:** Core implementation is coherent and builds successfully. The local integration checks passed against an isolated MySQL 9.6 instance. MySQL 8 was not available, so MySQL 8 compatibility and performance are not yet verified on the target engine.

## 1. Overall implementation status

The project has the requested frontend, Spring Boot backend, SQL initialization, and documentation structure. The controller-service-repository separation is clear. The API performs an exact match through Spring Data JPA, and the SQL schema makes username equality case-sensitive and unique.

The implementation is suitable as a functional starting point. It is not evidence of capacity for billions of usernames: the API was exercised against five sample rows, on one local process and one local database instance.

## 2. Frontend audit results

- React entry points and component boundaries are clear: `App`, the checker page, input/status components, a hook, and an Axios service.
- Vite uses the React and Tailwind CSS v4 plugins. Tailwind v4 is configured through its Vite plugin and CSS import, so a separate Tailwind config file is not required for this setup.
- Axios has a configurable API base URL, a five-second timeout, and sends only the username query parameter.
- Input checks happen locally; valid input is checked after a 350 ms debounce. Cleanup clears the timer and aborts an in-flight request.
- The hook also guards state updates after cleanup. This closes a narrow stale-response race where cancellation arrives after a response has already completed.
- Loading, available, taken, invalid, and server-error states are represented. Backend HTTP 400 responses now map to the invalid state instead of being shown as connectivity failures.
- The maximum is configurable using `VITE_USERNAME_MAX_LENGTH` and should match backend `USERNAME_MAX_LENGTH`. Both are capped at the 64-character database column capacity.
- The layout uses responsive CSS and the production bundle completed successfully.
- No frontend test script or test files are present. There is no client-side caching; each distinct valid input eventually requests the API. This is acceptable for the initial scope.
- `@vitejs/plugin-react` was moved to `devDependencies` because it is build tooling.

## 3. Backend audit results

- Maven is configured for Java release 21 and Spring Boot 3.5.16. `mvn clean verify` passed with JDK 21.0.9 explicitly selected.
- Spring Web, Data JPA, JDBC, Bean Validation, and MySQL Connector/J are present. Credentials, URL, pool size, port, CORS origin, and username limit are environment-configurable; no password is hardcoded.
- Constructor injection is used. The controller delegates to the service, and the repository is responsible for persistence access.
- The existence method generated this SQL on the audit database:

  ```sql
  SELECT u1_0.id FROM usernames u1_0 WHERE u1_0.username = ? LIMIT ?
  ```

  It is an exact equality predicate, fetches at most the ID, and does not hydrate a complete entity or load rows into a Java collection. The execution plan used the unique username index.
- `responseTimeMs` is measured with `System.nanoTime()` around the repository call. It includes application-side repository/JPA work and the JDBC round trip (including any pool wait); it is **not** pure MySQL execution time and does **not** measure the full HTTP request, controller validation, JSON serialization, or network-to-client time.
- Global handling returned JSON with HTTP 400 for invalid/missing input and HTTP 500 for a runtime SQL failure. The error response does not expose SQL details; the exception is logged server-side.
- Structured console logging is enabled. CORS is restricted to the configured origin; an OPTIONS preflight from `http://localhost:5173` returned HTTP 200 with the expected allow-origin and GET/OPTIONS headers.
- Maven reported no test source files, so the successful `verify` run did not execute application tests. There are no backend test classes beyond the placeholder test directory.

## 4. Database audit results

`database/schema.sql` was applied successfully to a disposable MySQL 9.6 instance. The created table reported `InnoDB` and `utf8mb4_0900_bin`. The username column is `VARCHAR(64) NOT NULL`; `uq_usernames_username` is a unique B-tree index. The database name is consistently `username_checker`.

The sample rows include `Ronit`, `ronit`, and `RONIT` as distinct values. The checks returned each case variant independently. `ronit123` and `ronit_123` were absent and checked as available through the API. `ronit@123` was rejected by API validation before a database lookup.

Traditional `EXPLAIN` for the equivalent exact lookup returned:

| Plan field | Result |
| --- | --- |
| Access type | `const` |
| Key | `uq_usernames_username` |
| Estimated rows | 1 |
| Extra | `Using index` |

This confirms index selection on the sample instance. The dataset is tiny, and the plan is not a performance guarantee at production scale. The MySQL server available locally was version **9.6.0**, not MySQL 8; repeat these checks against the intended MySQL 8 release before deployment.

## 5. API integration testing results

Requests were made to the locally running application against the disposable MySQL 9.6 instance:

| Input | Result | HTTP |
| --- | --- | ---: |
| `ronit` | `available: false` | 200 |
| `Ronit` | `available: false` | 200 |
| `RONIT` | `available: false` | 200 |
| `ronit123` | `available: true` | 200 |
| `ronit_123` | `available: true` | 200 |
| `ronit@123` | Invalid username JSON error | 400 |
| Empty `username` | Invalid username JSON error | 400 |
| Missing `username` parameter | Required parameter JSON error | 400 |
| Runtime SQL failure (sample table removed in disposable DB) | Generic server error JSON | 500 |

All responses in these checks were valid JSON. The SQL failure case confirms runtime data access exceptions are converted to HTTP 500. It does not test recovery after a database restart.

## 6. Build and test results

- `npm install`: completed; 109 packages audited, zero vulnerabilities reported at install time.
- `npm run build`: passed after the audit fixes using Vite 8.4.0.
- Frontend tests: none available; `package.json` has no test script.
- `mvn clean verify` with JDK 21.0.9: **BUILD SUCCESS**. Maven compiled 10 source files with `--release 21`; no test classes were present, so no tests ran.
- The initial Maven attempt was blocked by sandbox access to the default Maven cache. The requested verification was rerun successfully with the approved local dependency access.

## 7. Performance baseline

Method: 20 warm-up requests followed by 500 sequential exact-match API requests over one persistent local HTTP connection to the same machine. Every request checked the existing username `ronit`; the database had only five sample rows. The result is a local functional baseline, not a capacity benchmark.

| Measurement | Average | Minimum | Maximum | Requests |
| --- | ---: | ---: | ---: | ---: |
| Client-observed API latency (ms) | 2.454 | 1.563 | 31.844 | 500 measured; 500 successful, 0 failed |
| API `responseTimeMs` (repository-call elapsed, ms) | 0.803 | 0.490 | 2.320 | Same 500 responses |
| MySQL Performance Schema statement time (ms) | 0.0828 | 0.0440 | 0.2670 | 520 statements, including 20 warm-ups |

The API values are end-to-end from a local HTTP client and include HTTP/application overhead. `responseTimeMs` times the service's repository call and includes application/JDBC overhead. Performance Schema reports server-side statement execution time, excluding client HTTP, Java processing, and the JDBC/network round trip. Its 520 samples comprise the 20 warm-ups plus the 500 measured requests after the summary counters were reset. No latency figure is fabricated or extrapolated to larger datasets.

## 8. Bugs discovered

1. AbortController cleanup alone did not prevent an already-completed stale request from setting state after a newer input was entered. The hook now guards updates from cleaned-up requests.
2. The frontend assumed a fixed 64-character maximum while the backend limit is configurable. The frontend limit is now configurable and can be aligned through `VITE_USERNAME_MAX_LENGTH`; backend HTTP 400 responses are also classified as invalid input.
3. The React Vite plugin was declared as a production dependency even though it is only used by Vite configuration. It is now a development dependency.

No issue was found in the existence query's exact-match/index usage during the integration run.

## 9. Changes made during the audit

- Added a current-request guard to the username-check hook to prevent stale state updates after cancellation.
- Added `VITE_USERNAME_MAX_LENGTH` and shared that configured bound with the input limit/counter.
- Mapped backend validation responses to the frontend invalid state.
- Moved `@vitejs/plugin-react` to `devDependencies` and refreshed the npm lockfile.
- Added this audit report.

## 10. Remaining limitations

- MySQL 8 was not available; all executed SQL/API checks used MySQL 9.6.0.
- The sample table has five rows. Neither the B-tree footprint nor the 10-billion-row storage/capacity goal has been measured.
- The performance run was sequential, local, and used a persistent HTTP connection. It did not test concurrency, cold starts, connection saturation, production network latency, or sustained throughput.
- `responseTimeMs` is a service/repository-call metric, not a pure database timer or full request timer. For stable production observability, use request-level metrics/tracing and database-side query metrics rather than interpreting this field as end-to-end latency.
- `DB_POOL_SIZE` defaults to 10 and is configurable, but there is no load-based pool sizing or saturation monitoring in this scaffold.
- The JPA repository also exposes generic CRUD methods internally; current service/controller code only uses exact existence lookup and exposes no registration or user-management API.
- No automated frontend or backend tests exist yet.

## 11. Recommendations for the next phase

1. Repeat schema, collation, query-plan, and API integration checks on the exact supported MySQL 8 release and deployment platform.
2. Add automated tests for case distinctions, available/taken outcomes, invalid and missing input, and database exceptions; add a frontend test for cancellation/race behavior.
3. Establish a reproducible benchmark with realistic row counts, representative key distributions, concurrency levels, warm and cold cache runs, and explicit throughput/error-rate targets.
4. Estimate storage and index memory for the full username representation, InnoDB primary/secondary index overhead, replicas, backups, and recovery time before choosing a single-node capacity target.
5. Track request latency separately from JDBC/repository and MySQL execution time, and observe Hikari pool wait, active connections, timeouts, and database saturation.
6. Revisit identifier and username storage representation only after requirements for allowed characters, Unicode equivalence, case semantics, and maximum length are fixed. Preserve the case-sensitive exact-match contract when evaluating any future design.
7. Evaluate horizontal capacity and operational recovery requirements as a separate architecture exercise. No cache, broker, Bloom filter, or additional database has been introduced in this audit.
