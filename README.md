# Username Availability Checker

An exact, case-sensitive username existence checker. It does not register users, authenticate users, or manage profiles.

## Requirements

- Java 21 and Maven 3.9+
- Node.js 22.12+ and npm
- MySQL 8.0+
- Redis 7 (or Docker Compose)
- Python 3 for the optional local benchmark

## 1. Initialize MySQL

```sh
mysql -u root -p < database/schema.sql
mysql -u root -p username_checker < database/sample-data.sql
```

The `username` column is `VARCHAR(64)` with `utf8mb4_0900_bin` collation and a unique B-tree index. This preserves `Ronit`, `ronit`, and `RONIT` as different values. Hibernate validates the schema at startup; it does not create or alter it.

Start Redis for the optional cache and Bloom Filter:

```sh
docker compose up -d redis
```

The application still starts and checks usernames through MySQL if Redis is unavailable. Bloom Filter negative answers are disabled by default because this repository has no synchronized username write API; enable `BLOOM_AUTHORITATIVE_NEGATIVES_ENABLED` only when every writer maintains the filter before transaction commit.

## 2. Start the backend

In a terminal from the project root, set the local MySQL connection and start Spring Boot:

```sh
export DB_URL='jdbc:mysql://localhost:3306/username_checker?useUnicode=true&characterEncoding=utf8&connectionTimeZone=UTC'
export DB_USERNAME='root'
export DB_PASSWORD='your-local-password'
cd backend
mvn spring-boot:run
```

The API listens on `http://localhost:8080`. Set `FRONTEND_ORIGIN` if the frontend uses a different origin. Set `USERNAME_MAX_LENGTH` to a value from 1 to 64 if the application should accept a smaller maximum.

Redis configuration includes `REDIS_HOST`, `REDIS_PORT`, `REDIS_TIMEOUT`, `REDIS_CACHE_TTL` (default `30s`), and `REDIS_CACHE_ENABLED`. Bloom settings include `BLOOM_ENABLED`, `BLOOM_EXPECTED_INSERTIONS`, `BLOOM_FALSE_POSITIVE_PROBABILITY`, `BLOOM_FILTER_NAME`, `BLOOM_INITIALIZATION_BATCH_SIZE`, and `BLOOM_INITIALIZATION_TIMEOUT`. Bloom negatives remain verified against MySQL even if `BLOOM_AUTHORITATIVE_NEGATIVES_ENABLED=true`, because this project cannot synchronize external database writers.

## 3. Start the frontend

In another terminal from the project root:

```sh
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`. The page checks valid input after a 350 ms debounce. Set `VITE_API_BASE_URL` if the backend is not at `http://localhost:8080`. If using a backend length below 64, set `VITE_USERNAME_MAX_LENGTH` to the same value.

## Run automated checks

```sh
cd frontend
npm test
npm run build

cd ../backend
mvn clean verify
```

The opt-in MySQL repository integration test runs when `DB_TEST_URL` is set. For example, point it at a disposable database initialized with the schema:

```sh
DB_TEST_URL='jdbc:mysql://localhost:3306/username_checker_test?connectionTimeZone=UTC' \
DB_TEST_USERNAME='root' DB_TEST_PASSWORD='your-local-password' \
mvn -Dtest=UsernameRepositoryMySqlIntegrationTest test
```

See [DATABASE_DESIGN.md](docs/DATABASE_DESIGN.md) for MySQL 8 verification commands.

## Reproduce the benchmark

The benchmark drops/recreates `usernames` only in its dedicated benchmark database. Do not point it at production or the development database.

```sh
# From the project root. Configure credentials for a local disposable MySQL server.
export DB_HOST='127.0.0.1'
export DB_PORT='3306'
export DB_USERNAME='root'
export DB_PASSWORD='your-local-password'

# Seed 500 deterministic usernames first.
python3 database/benchmark.py --rows 500 --seed-only
```

Start a second backend instance against the benchmark database (use another port if the development backend is running):

```sh
export DB_URL='jdbc:mysql://localhost:3306/username_checker_benchmark?useUnicode=true&characterEncoding=utf8&connectionTimeZone=UTC'
export SERVER_PORT='8081'
cd backend
mvn spring-boot:run
```

In another terminal, run 100 requests for each lookup type at all requested concurrency levels:

```sh
# From the project root, in a terminal where the benchmark API is running.
DB_HOST=127.0.0.1 DB_PORT=3306 DB_USERNAME=root DB_PASSWORD='your-local-password' \
python3 database/benchmark.py --rows 500 --database username_checker_benchmark \
  --base-url http://127.0.0.1:8081 --requests 100 \
  --concurrency 1 10 25 50 100 --skip-seed \
  --output docs/performance-baseline-500.json
```

The script emits one JSON result per lookup type and concurrency pair. It supports `--rows 10000`, `100000`, `500000`, or `1000000` subject to available disk, time, and database capacity. The committed baseline uses 500 rows and is not a projection to larger datasets.

## API

```http
GET /api/v1/usernames/check?username=ronit
```

The response includes `username`, `available`, `message`, and `responseTimeMs`. Invalid input returns HTTP 400; unexpected server/data-access errors return HTTP 500. `responseTimeMs` measures the service repository call, not end-to-end API latency.

See [API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md), [PROJECT_OVERVIEW.md](docs/PROJECT_OVERVIEW.md), [INITIAL_ARCHITECTURE.md](docs/INITIAL_ARCHITECTURE.md), and [FINAL_IMPLEMENTATION_REPORT.md](docs/FINAL_IMPLEMENTATION_REPORT.md) for details and current verification results.

See [REDIS_IMPLEMENTATION.md](docs/REDIS_IMPLEMENTATION.md), [BLOOM_FILTER_IMPLEMENTATION.md](docs/BLOOM_FILTER_IMPLEMENTATION.md), [UPDATED_SYSTEM_ARCHITECTURE.md](docs/UPDATED_SYSTEM_ARCHITECTURE.md), and [PERFORMANCE_COMPARISON.md](docs/PERFORMANCE_COMPARISON.md) for the caching design, Bloom initialization/safety rules, architecture, and benchmark methodology.

No credentials are committed. Use environment variables or local ignored `.env` files; never commit real secrets.
