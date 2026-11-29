# Project Overview

Username Availability Checker checks whether an exact username is present in MySQL. It does not create accounts, authenticate users, or manage user profiles.

## User flow

1. The user types an ASCII username containing letters, digits, or underscores.
2. The React hook validates the input locally and waits 350 ms after the most recent keystroke.
3. Axios sends `GET /api/v1/usernames/check?username=...` for valid values.
4. Spring validates the query parameter, delegates to the service, and checks the unique username index.
5. The UI displays available/taken/invalid/error status and the backend repository-call elapsed time for successful checks.

## Project areas

- `frontend/`: React, Vite, Tailwind CSS, Axios, Vitest, and React Testing Library.
- `backend/`: Java 21 and Spring Boot API, validation, JPA repository, and tests.
- `database/`: schema/sample SQL and a configurable local benchmark script.
- `docs/`: implementation, architecture, database, API, audit, and benchmark reports.

See [README.md](../README.md) for startup instructions and [FINAL_IMPLEMENTATION_REPORT.md](FINAL_IMPLEMENTATION_REPORT.md) for the current verification results.
