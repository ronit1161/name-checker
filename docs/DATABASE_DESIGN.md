# Database Design and Verification

## Schema

Database: `username_checker`  
Table: `usernames`

| Column | Definition | Purpose |
| --- | --- | --- |
| `id` | `BIGINT AUTO_INCREMENT PRIMARY KEY` | Internal row identifier |
| `username` | `VARCHAR(64) NOT NULL` | Exact username value |
| `created_at` | `TIMESTAMP DEFAULT CURRENT_TIMESTAMP` | Row creation time |

The table uses InnoDB and `utf8mb4`. The username column and table use `utf8mb4_0900_bin`. `uq_usernames_username` is a unique B-tree index created by the unique constraint. `VARCHAR(64)` agrees with backend and frontend validation limits; `USERNAME_MAX_LENGTH` and `VITE_USERNAME_MAX_LENGTH` may lower the effective limit but must not exceed 64.

## MySQL 8 compatibility

`utf8mb4_0900_bin` is an 8.0-series collation, so the schema requires MySQL 8.0 or later. The DDL uses InnoDB, `BIGINT`, `VARCHAR`, `TIMESTAMP`, and a unique constraint. This workspace did not have MySQL 8; the schema and repository integration were executed on MySQL 9.6.0 only. Run the commands below on the exact MySQL 8 release used for deployment before treating MySQL 8 as verified.

```sh
# From the project root. Apply schema and sample rows.
mysql -u root -p < database/schema.sql
mysql -u root -p username_checker < database/sample-data.sql

# Confirm engine, collation, and physical index type/uniqueness.
mysql -u root -p username_checker -e "SHOW TABLE STATUS LIKE 'usernames'"
mysql -u root -p username_checker -e "SHOW CREATE TABLE usernames"
mysql -u root -p username_checker -e "SHOW INDEX FROM usernames"

# Each query should return exactly its corresponding case variant.
mysql -u root -p username_checker -e "SELECT username FROM usernames WHERE username='Ronit'"
mysql -u root -p username_checker -e "SELECT username FROM usernames WHERE username='ronit'"
mysql -u root -p username_checker -e "SELECT username FROM usernames WHERE username='RONIT'"

# Inspect the plan for the same bounded exact lookup used by the repository.
mysql -u root -p username_checker -e "EXPLAIN FORMAT=TRADITIONAL SELECT id FROM usernames WHERE username='ronit' LIMIT 1"
```

The plan should list `uq_usernames_username` as the chosen key for the equality predicate. Confirm `Non_unique=0` and `Index_type=BTREE` in `SHOW INDEX`. The optimizer's choice on a very small sample table is not a large-table performance guarantee.

To collect per-statement timings in the benchmark JSON on a disposable local server, Performance Schema's history-long consumer must be enabled. Check it with:

```sh
mysql -u root -p -e "SELECT NAME, ENABLED FROM performance_schema.setup_consumers WHERE NAME='events_statements_history_long'"
```

If it is disabled, the benchmark falls back to digest-summary deltas. On an isolated benchmark server only, enable statement history with:

```sh
mysql -u root -p -e "UPDATE performance_schema.setup_consumers SET ENABLED='YES' WHERE NAME='events_statements_history_long'"
```

The test run used the history-long consumer on a temporary MySQL 9.6 server. It was enabled only on that disposable instance.

## Benchmark database safety

`database/benchmark.py` uses `username_checker_benchmark` by default, refuses the development database name `username_checker`, and recreates the `usernames` table when seeding. Use a disposable database and dedicated credentials. Do not point `--database` at production data.
