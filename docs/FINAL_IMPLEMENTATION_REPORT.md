# Final Implementation Report

**Status:** Implementation, automated tests, local database integration, and a small reproducible benchmark are complete. MySQL 8 was not available locally; the database checks below ran on MySQL 9.6.0 and must be repeated on the target MySQL 8 release.

## 1. Final architecture

The single-page React client validates the typed username, waits 350 ms, and sends a GET request through Axios. `AbortController` cancels the prior request when the input changes, and a current-request guard prevents stale responses from updating the screen.

Spring MVC validates the query parameter and delegates to `UsernameService`. The service calls `UsernameRepository.existsByUsername`, which Spring Data JPA implements as a bounded select of the identifier with exact equality. MySQL remains the source of truth; no username collection, cache, broker, secondary database, or registration endpoint exists.

## 2. Technology stack

- **Frontend:** React 19, Vite 8, JavaScript, Tailwind CSS 4, Axios, Vitest 5, React Testing Library, jsdom.
- **Backend:** Java 21, Spring Boot 3.5.16, Spring Web, Spring Data JPA, Spring JDBC, Bean Validation, Maven, MySQL Connector/J.
- **Database:** MySQL, InnoDB, `utf8mb4`, `utf8mb4_0900_bin`, unique B-tree username index.
- **Benchmark:** Python standard library, `mysql` CLI, HTTP API. No load-test service or extra runtime database technology is required.

## 3. Database design

`username_checker.usernames` contains `id BIGINT AUTO_INCREMENT`, `username VARCHAR(64)`, and `created_at TIMESTAMP`. `username` is non-null and has the unique constraint/index `uq_usernames_username`. It uses `utf8mb4_0900_bin`, preserving case in equality comparisons. The Java and frontend configured maximums may be reduced but cannot exceed the database's 64-character capacity.

The DDL and sample inserts were applied on MySQL 9.6.0. Inspection reported InnoDB, `utf8mb4_0900_bin`, and a unique BTREE index. The equivalent exact `SELECT ... WHERE username = ? LIMIT 1` plan selected `uq_usernames_username` (`const`, one estimated row, covering index). The opt-in repository integration test passed against MySQL 9.6.0. MySQL 8 is **not locally verified**.

See [DATABASE_DESIGN.md](DATABASE_DESIGN.md) for exact MySQL 8 setup, collation/index inspection, case checks, and `EXPLAIN` commands.

## 4. API documentation

`GET /api/v1/usernames/check?username={username}` returns HTTP 200 with the original username, `available`, a message, and measured `responseTimeMs`. It accepts ASCII letters, digits, and underscores; default maximum length is 64.

Empty, missing, invalid-character, and over-length input return HTTP 400 JSON. Unexpected and runtime database failures return generic HTTP 500 JSON without exposing SQL details. CORS permits GET/OPTIONS from `FRONTEND_ORIGIN`.

`responseTimeMs` measures the repository call elapsed inside the service. It includes JPA/JDBC and the database round trip, but excludes controller validation and HTTP response serialization/client network time. The benchmark records client-observed HTTP time separately and MySQL statement timer values when Performance Schema provides them. See [API_DOCUMENTATION.md](API_DOCUMENTATION.md).

## 5. Frontend functionality

The page automatically checks valid input after a 350 ms debounce. Invalid input does not issue a request. A pending timeout is cleared, active Axios requests receive an abort signal, and late responses are ignored. Available, taken, invalid, server-error, and checking states are shown. Successful responses display the backend `responseTimeMs` value in milliseconds.

The maximum can be set with `VITE_USERNAME_MAX_LENGTH`; keep it aligned with `USERNAME_MAX_LENGTH`. The frontend production build passed.

## 6. Backend implementation

The controller, service, repository, entity, response record, custom validator, CORS config, and global exception handler follow the existing package structure. Constructor injection is used. The exact repository lookup returns a boolean and does not materialize all usernames or complete entity records. Database credentials are environment-only; the committed example has an empty password.

## 7. Automated test results

- **Frontend:** `npm test` — 9 tests passed. Coverage includes input rendering, the 350 ms debounce, available/taken/invalid/error display, response-time display, suppressing requests for invalid input, aborting prior requests, and stale-response protection.
- **Frontend build:** `npm run build` — passed on Vite 8.4.0.
- **Backend:** `mvn clean verify` under JDK 21.0.9 — passed. 11 unit/MVC tests passed; the opt-in database test was skipped because `DB_TEST_URL` was unset.
- **Database integration:** `mvn -Dtest=UsernameRepositoryMySqlIntegrationTest test` with `DB_TEST_URL` pointing to the disposable local MySQL 9.6.0 instance — 1 test passed. It inserted case variants and confirmed exact-case repository lookup and a missing mixed-case value.

## 8. Database verification results

The schema was applied and inspected on MySQL 9.6.0. `Ronit`, `ronit`, and `RONIT` were independently present and compared as distinct values. The API returned unavailable for all three because each exact value existed. `ronit123` and `ronit_123` returned available. `ronit@123` was rejected before repository access.

MySQL 8 compatibility is supported by the schema's MySQL 8 collation choice but not claimed as tested. Run the documented commands in [DATABASE_DESIGN.md](DATABASE_DESIGN.md) on MySQL 8 to verify the target version's metadata and actual plan.

## 9. Performance benchmark results

The repeatable benchmark is [benchmark.py](../database/benchmark.py). It creates deterministic `user_##########` names in a separate `username_checker_benchmark` database and tests a fixed existing key, generated non-existing names, and deterministic random existing keys. It supports configurable rows, requests, concurrency, seed, and output file. It refuses the development database name and never loads the dataset into a Java/Python collection.

**Executed sample:** 500 rows; 100 requests per lookup type at each concurrency level (1, 10, 25, 50, 100); 15 cases; 1,500 total requests; all 1,500 succeeded; 0 failed; 0% errors. The API ran on JDK 21.0.9 and the database server was MySQL 9.6.0 on the same machine. These results do not extrapolate to larger tables.

The summary below averages the three per-scenario distributions at each concurrency level; p50/p95/p99 are arithmetic means of each scenario's corresponding percentile, not percentiles of one pooled distribution. RPS is combined across the three scenarios (`300 / sum(case durations)`). Full per-scenario metrics, including min/max and all percentiles, are in [performance-baseline-500.json](performance-baseline-500.json).

| Concurrent workers | HTTP avg ms | Mean scenario p50 ms | Mean scenario p95 ms | Mean scenario p99 ms | HTTP min–max ms | Backend repository avg ms | MySQL statement avg ms | Combined req/s | Errors |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 1 | 3.545 | 3.472 | 4.268 | 5.010 | 2.539–7.351 | 1.068 | 0.1030 | 276.00 | 0 |
| 10 | 5.789 | 5.678 | 7.733 | 8.631 | 2.585–10.764 | 1.273 | 0.1017 | 1,630.32 | 0 |
| 25 | 10.024 | 9.211 | 17.356 | 20.643 | 3.260–27.435 | 1.349 | 0.0948 | 1,781.19 | 0 |
| 50 | 9.268 | 8.154 | 15.825 | 19.893 | 3.164–26.658 | 1.266 | 0.0964 | 1,877.69 | 0 |
| 100 | 9.768 | 9.300 | 16.279 | 21.088 | 2.878–24.399 | 1.310 | 0.0991 | 1,759.11 | 0 |

Client latency is measured around each local HTTP request. Backend latency is the response's repository-call timer. MySQL values are `TIMER_WAIT` from Performance Schema `events_statements_history_long`; the history consumer was enabled on this isolated server only. Each case captured 100 MySQL statements. That server-side value excludes HTTP, Java processing, and JDBC transport. The 500-row table, local environment, and 100 requests per case are a smoke-level baseline, not a production capacity test.

## 10. Known limitations

- MySQL 8 was not available locally; all database verification and opt-in integration testing used MySQL 9.6.0.
- The executed benchmark used 500 rows. Larger supported script sizes (10k, 100k, 500k, and 1m) were not executed for this report.
- Benchmark requests are short local runs, not sustained load tests. They do not establish billion-row latency, throughput, index size, or storage requirements.
- Performance Schema history may be disabled or have a smaller event capacity on other servers; the script falls back to digest-summary deltas when history is disabled.
- Hikari pool size remains configurable with a default of 10 and has not been tuned under production workloads.
- Benchmark seeding recreates the `usernames` table in the selected benchmark database. Use a disposable database.
- There is no automated test that starts a complete browser + API + production MySQL 8 stack in CI.

## 11. Run the complete application

Follow the three-terminal startup flow in [README.md](../README.md): initialize MySQL, start the backend with `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`, then start the Vite frontend. The optional benchmark requires a dedicated disposable database and the commands shown in the README.
