# Initial Architecture

## Request path

```text
React input
  -> local format/length validation
  -> 350 ms debounce and AbortController
  -> Axios GET /api/v1/usernames/check
  -> UsernameController
  -> UsernameService
  -> UsernameRepository.existsByUsername
  -> MySQL unique B-tree on usernames.username
```

The browser only submits valid values. The API independently validates every request and preserves the submitted case. The controller remains thin; the service interprets repository existence as availability and constructs the response DTO.

## Persistence and equality

MySQL is the source of truth. The `usernames.username` column is `VARCHAR(64)` with `utf8mb4_0900_bin` collation and a unique constraint. The constraint provides a unique B-tree index. Spring Data JPA emits a bounded select of the primary key for the derived existence lookup; it does not hydrate the full entity.

## Timing and cancellation

The API `responseTimeMs` field measures elapsed time around `UsernameRepository.existsByUsername`, including JPA/JDBC and the round trip to the database. It excludes controller validation and HTTP response serialization/network time. The client benchmark separately measures full local HTTP request latency. MySQL statement execution time is measured separately through Performance Schema when available.

On input changes, the frontend clears a pending timer and aborts the previous request. A request generation guard also prevents a completed old request from overwriting the current result if cancellation races with completion.

## Runtime configuration

Database URL, user, password, connection-pool size, frontend CORS origin, server port, and backend username length are configured through environment variables. Hibernate validates rather than creates or mutates the schema. SQL scripts are applied explicitly.

The architecture is a single API application and a single MySQL database. It has no registration flow, cache, broker, queue, or secondary database. Billion-row capacity has not been demonstrated.
