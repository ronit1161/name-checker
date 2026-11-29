#!/usr/bin/env python3
"""Seed an isolated benchmark database and measure the local HTTP API."""

import argparse
import concurrent.futures
import http.client
import json
import math
import os
import platform
import random
import shutil
import statistics
import subprocess
import tempfile
import threading
import time
import sys
from urllib.error import HTTPError, URLError
from urllib.parse import quote, urlsplit
from urllib.request import Request, urlopen


def mysql_defaults_file(directory):
    path = os.path.join(directory, "mysql-client.cnf")
    def quote_option(value):
        return str(value).replace("\\", "\\\\").replace('"', '\\"').replace("\n", "\\n")

    with open(path, "w", encoding="utf-8") as defaults:
        defaults.write("[client]\n")
        defaults.write(f'host="{quote_option(os.getenv("DB_HOST", "127.0.0.1"))}"\n')
        defaults.write(f'port="{quote_option(os.getenv("DB_PORT", "3306"))}"\n')
        defaults.write(f'user="{quote_option(os.getenv("DB_USERNAME", "root"))}"\n')
        defaults.write(f'password="{quote_option(os.getenv("DB_PASSWORD", ""))}"\n')
    os.chmod(path, 0o600)
    return path


def mysql_command(defaults_path, *args):
    return ["mysql", f"--defaults-extra-file={defaults_path}", *args]


def seed_database(defaults_path, database, rows, batch_size):
    database_sql = f"`{database}`"
    setup_sql = f"""
CREATE DATABASE IF NOT EXISTS {database_sql} CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin;
USE {database_sql};
DROP TABLE IF EXISTS usernames;
CREATE TABLE usernames (
  id BIGINT NOT NULL AUTO_INCREMENT,
  username VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  CONSTRAINT uq_usernames_username UNIQUE (username)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_bin;
"""
    subprocess.run(mysql_command(defaults_path, "--execute", setup_sql), check=True)

    process = subprocess.Popen(
        mysql_command(defaults_path, "--database", database),
        stdin=subprocess.PIPE,
        text=True,
        encoding="utf-8",
    )
    try:
        for start in range(0, rows, batch_size):
            end = min(start + batch_size, rows)
            values = ",".join(f"('user_{number:010d}')" for number in range(start, end))
            process.stdin.write(f"INSERT INTO usernames (username) VALUES {values};\n")
            if end % (batch_size * 10) == 0 or end == rows:
                print(f"Seeded {end:,} / {rows:,} usernames", file=__import__("sys").stderr)
        process.stdin.close()
        exit_code = process.wait()
        if exit_code != 0:
            raise subprocess.CalledProcessError(exit_code, process.args)
    except Exception:
        process.kill()
        process.wait()
        raise
    subprocess.run(
        mysql_command(defaults_path, "--database", database, "--execute", "ANALYZE TABLE usernames"),
        check=True,
    )


def statement_totals(defaults_path, database):
    try:
        history_enabled = subprocess.check_output(
            mysql_command(
                defaults_path,
                "--batch",
                "--skip-column-names",
                "--execute",
                "SELECT ENABLED FROM performance_schema.setup_consumers "
                "WHERE NAME='events_statements_history_long'",
            ),
            text=True,
            stderr=subprocess.DEVNULL,
        ).strip() == "YES"
        if history_enabled:
            query = (
                "SELECT COALESCE(MAX(TIMER_START),0) "
                "FROM performance_schema.events_statements_history_long "
                f"WHERE CURRENT_SCHEMA='{database}' AND DIGEST_TEXT LIKE 'SELECT%FROM%usernames%'"
            )
            high_water = int(subprocess.check_output(
                mysql_command(defaults_path, "--batch", "--skip-column-names", "--execute", query),
                text=True,
                stderr=subprocess.DEVNULL,
            ).strip())
            return "history_long", high_water, 0

        query = (
            "SELECT COUNT_STAR, SUM_TIMER_WAIT "
            "FROM performance_schema.events_statements_summary_by_digest "
            f"WHERE SCHEMA_NAME='{database}' AND DIGEST_TEXT LIKE 'SELECT%FROM%usernames%' "
            "ORDER BY COUNT_STAR DESC LIMIT 1"
        )
        output = subprocess.check_output(
            mysql_command(defaults_path, "--batch", "--skip-column-names", "--execute", query),
            text=True,
            stderr=subprocess.DEVNULL,
        ).strip()
        if not output:
            return "digest_summary", 0, 0
        count, timer_ps = (int(value) for value in output.split("\t"))
        return "digest_summary", count, timer_ps
    except (OSError, subprocess.CalledProcessError, ValueError):
        return None


def statement_measurement(defaults_path, database, before, after):
    if not before or not after or before[0] != after[0]:
        return None
    if before[0] == "history_long":
        query = (
            "SELECT COUNT(*), COALESCE(SUM(TIMER_WAIT),0) "
            "FROM performance_schema.events_statements_history_long "
            f"WHERE CURRENT_SCHEMA='{database}' AND DIGEST_TEXT LIKE 'SELECT%FROM%usernames%' "
            f"AND TIMER_START > {before[1]} AND TIMER_START <= {after[1]}"
        )
        try:
            output = subprocess.check_output(
                mysql_command(defaults_path, "--batch", "--skip-column-names", "--execute", query),
                text=True,
                stderr=subprocess.DEVNULL,
            ).strip()
            count, timer_ps = (int(value) for value in output.split("\t"))
        except (OSError, subprocess.CalledProcessError, ValueError):
            return None
        source = "events_statements_history_long"
    else:
        count = after[1] - before[1]
        timer_ps = after[2] - before[2]
        source = "events_statements_summary_by_digest"
    if count <= 0:
        return None
    return {
        "source": source,
        "statement_count": count,
        "average_ms": round(timer_ps / count / 1_000_000_000, 4),
    }


def database_row_count(defaults_path, database):
    query = "SELECT COUNT(*) FROM usernames"
    output = subprocess.check_output(
        mysql_command(defaults_path, "--database", database, "--batch", "--skip-column-names", "--execute", query),
        text=True,
    ).strip()
    return int(output)


def percentile(values, percent):
    ordered = sorted(values)
    return ordered[max(0, math.ceil(percent / 100 * len(ordered)) - 1)]


def summarize(values):
    if not values:
        return None
    return {
        "average_ms": round(statistics.fmean(values), 4),
        "p50_ms": round(percentile(values, 50), 4),
        "p95_ms": round(percentile(values, 95), 4),
        "p99_ms": round(percentile(values, 99), 4),
        "minimum_ms": round(min(values), 4),
        "maximum_ms": round(max(values), 4),
    }


def benchmark_case(base_url, scenario, rows, requests, concurrency, seed, defaults_path, database):
    latencies = []
    repository_latencies = []
    successes = 0
    errors = 0
    endpoint = urlsplit(base_url)
    http_connections = threading.local()

    def request_username(username):
        connection = getattr(http_connections, "connection", None)
        if connection is None:
            connection_type = http.client.HTTPSConnection if endpoint.scheme == "https" else http.client.HTTPConnection
            connection = connection_type(endpoint.hostname, endpoint.port, timeout=10)
            http_connections.connection = connection
        path = f"{endpoint.path.rstrip('/')}/api/v1/usernames/check?username={quote(username, safe='')}"
        connection.request("GET", path, headers={"Accept": "application/json"})
        response = connection.getresponse()
        payload = json.loads(response.read())
        return response.status, payload

    def warm_worker(_):
        warm_barrier.wait(timeout=15)
        request_username("user_0000000000")

    def perform(index):
        if scenario in ("repeated_existing", "mixed") and (scenario == "repeated_existing" or index % 2 == 0):
            username = "user_0000000000"
        elif scenario == "repeated_unavailable":
            username = "missing_repeated"
        elif scenario == "unique_unavailable" or (scenario == "mixed" and index % 2 == 1):
            username = f"missing_{index:010d}"
        else:
            username = f"user_{random.Random(seed + index).randrange(rows):010d}"

        started = time.perf_counter_ns()
        try:
            status, payload = request_username(username)
            elapsed_ms = (time.perf_counter_ns() - started) / 1_000_000
            expected_available = scenario in ("repeated_unavailable", "unique_unavailable") or (
                scenario == "mixed" and index % 2 == 1
            )
            correct = payload.get("available") is expected_available
            return elapsed_ms, payload.get("responseTimeMs"), status == 200 and correct
        except (http.client.HTTPException, TimeoutError, OSError, json.JSONDecodeError):
            connection = getattr(http_connections, "connection", None)
            if connection is not None:
                connection.close()
                http_connections.connection = None
            elapsed_ms = (time.perf_counter_ns() - started) / 1_000_000
            return elapsed_ms, None, False

    # Warm one persistent HTTP connection per worker before taking measurements.
    warm_barrier = threading.Barrier(concurrency)
    executor = concurrent.futures.ThreadPoolExecutor(max_workers=concurrency)
    try:
        list(executor.map(warm_worker, range(concurrency)))
        before = statement_totals(defaults_path, database)
        diagnostics_before = diagnostics_snapshot(base_url)
        redis_memory_before = redis_used_memory_bytes()
        wall_start = time.perf_counter()
        for latency, repository_latency, success in executor.map(perform, range(requests)):
            latencies.append(latency)
            if repository_latency is not None:
                repository_latencies.append(float(repository_latency))
            if success:
                successes += 1
            else:
                errors += 1
        wall_seconds = time.perf_counter() - wall_start
    finally:
        executor.shutdown(wait=True)
    after = statement_totals(defaults_path, database)
    diagnostics_after = diagnostics_snapshot(base_url)
    redis_memory_after = redis_used_memory_bytes()

    counter_changes = counter_delta(diagnostics_before, diagnostics_after)
    cache_operations = (
        counter_changes.get("cacheHits", 0) + counter_changes.get("cacheMisses", 0)
        if counter_changes else 0
    )
    result = {
        "scenario": scenario,
        "concurrency": concurrency,
        "requests": requests,
        "successful_requests": successes,
        "failed_requests": errors,
        "error_rate_percent": round(errors * 100 / requests, 4),
        "requests_per_second": round(successes / wall_seconds, 2) if wall_seconds else 0,
        "measurement_duration_seconds": round(wall_seconds, 3),
        "client_http_latency": summarize(latencies),
        "backend_repository_call_latency": summarize(repository_latencies),
        "optimization_counter_delta": counter_changes,
        "cache_hit_ratio": (
            round(counter_changes.get("cacheHits", 0) / cache_operations, 6)
            if counter_changes and cache_operations else None
        ),
        "redis_used_memory_bytes_before": redis_memory_before,
        "redis_used_memory_bytes_after": redis_memory_after,
        "redis_used_memory_delta_bytes": (
            redis_memory_after - redis_memory_before
            if redis_memory_before is not None and redis_memory_after is not None else None
        ),
    }
    result["mysql_performance_schema_statement_time"] = statement_measurement(
        defaults_path, database, before, after
    )
    return result


def diagnostics_snapshot(base_url):
    """Read process-local diagnostics when the dev profile is enabled."""
    try:
        request = Request(f"{base_url.rstrip('/')}/internal/diagnostics", headers={"Accept": "application/json"})
        with urlopen(request, timeout=3) as response:
            return json.loads(response.read())
    except (HTTPError, URLError, TimeoutError, OSError, json.JSONDecodeError):
        return None


def counter_delta(before, after):
    if not before or not after:
        return None
    left = before.get("availability", {})
    right = after.get("availability", {})
    return {key: right.get(key, 0) - left.get(key, 0) for key in right}


def redis_used_memory_bytes():
    """Read Redis used_memory when redis-cli is installed and the server is reachable."""
    if shutil.which("redis-cli") is None:
        return None
    try:
        output = subprocess.check_output(
            ["redis-cli", "-h", os.getenv("REDIS_HOST", "127.0.0.1"),
             "-p", os.getenv("REDIS_PORT", "6379"), "INFO", "memory"],
            text=True, stderr=subprocess.DEVNULL, timeout=3,
        )
        for line in output.splitlines():
            if line.startswith("used_memory:"):
                return int(line.split(":", 1)[1])
    except (OSError, subprocess.CalledProcessError, subprocess.TimeoutExpired, ValueError):
        return None
    return None


def redis_server_info():
    if shutil.which("redis-cli") is None:
        return None
    try:
        output = subprocess.check_output(
            ["redis-cli", "-h", os.getenv("REDIS_HOST", "127.0.0.1"),
             "-p", os.getenv("REDIS_PORT", "6379"), "INFO", "server"],
            text=True, stderr=subprocess.DEVNULL, timeout=3,
        )
        return {key: value for line in output.splitlines() if ":" in line and not line.startswith("#")
                for key, value in [line.split(":", 1)] if key in ("redis_version", "process_id")}
    except (OSError, subprocess.CalledProcessError, subprocess.TimeoutExpired):
        return None


def redis_configuration_info():
    if shutil.which("redis-cli") is None:
        return None
    try:
        output = subprocess.check_output(
            ["redis-cli", "-h", os.getenv("REDIS_HOST", "127.0.0.1"),
             "-p", os.getenv("REDIS_PORT", "6379"), "CONFIG", "GET", "appendonly", "maxmemory-policy"],
            text=True, stderr=subprocess.DEVNULL, timeout=3,
        ).splitlines()
        return {output[index]: output[index + 1] for index in range(0, len(output) - 1, 2)}
    except (OSError, subprocess.CalledProcessError, subprocess.TimeoutExpired):
        return None


def runtime_metadata(defaults_path):
    java_version = None
    try:
        java_executable = os.path.join(os.getenv("JAVA_HOME", ""), "bin", "java")
        if not os.path.isfile(java_executable):
            java_executable = shutil.which("java") or "java"
        java_version = subprocess.run(
            [java_executable, "-version"], capture_output=True, text=True, timeout=5
        ).stderr.splitlines()[0]
    except (OSError, subprocess.TimeoutExpired, IndexError):
        pass
    mysql_version = None
    try:
        mysql_version = subprocess.check_output(
            mysql_command(defaults_path, "--batch", "--skip-column-names", "--execute", "SELECT VERSION()"),
            text=True, stderr=subprocess.DEVNULL, timeout=5,
        ).strip()
    except (OSError, subprocess.CalledProcessError, subprocess.TimeoutExpired):
        pass
    total_memory = None
    try:
        total_memory = os.sysconf("SC_PAGE_SIZE") * os.sysconf("SC_PHYS_PAGES")
    except (AttributeError, OSError, ValueError):
        pass
    return {
        "machine_platform": platform.platform(),
        "cpu_count": os.cpu_count(),
        "total_memory_bytes": total_memory,
        "java_version": java_version,
        "mysql_server_version": mysql_version,
        "redis_server": redis_server_info(),
        "redis_configuration": redis_configuration_info(),
        "redis_host": os.getenv("REDIS_HOST", "127.0.0.1"),
        "redis_port": int(os.getenv("REDIS_PORT", "6379")),
        "cpu_usage_percent": None,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rows", type=int, default=10_000, help="deterministic dataset size (default: 10000)")
    parser.add_argument("--requests", type=int, default=200, help="requests per scenario/concurrency pair")
    parser.add_argument("--concurrency", type=int, nargs="+", default=[1, 10, 25, 50, 100])
    parser.add_argument("--batch-size", type=int, default=1_000, help="rows per INSERT statement")
    parser.add_argument("--base-url", default=os.getenv("BENCH_API_URL", "http://localhost:8080"))
    parser.add_argument("--database", default=os.getenv("BENCH_DB", "username_checker_benchmark"))
    parser.add_argument("--seed", type=int, default=20261128)
    parser.add_argument("--output", help="optional JSON file for all measured results")
    parser.add_argument("--configuration", choices=(
        "mysql-only", "mysql-redis", "mysql-redis-bloom", "mysql-redis-bloom-safe"
    ),
                        default="unspecified", help="label for externally configured backend mode")
    seed_mode = parser.add_mutually_exclusive_group()
    seed_mode.add_argument("--seed-only", action="store_true", help="create/recreate the dedicated benchmark table and exit")
    seed_mode.add_argument("--skip-seed", action="store_true", help="benchmark existing data without recreating the table")
    args = parser.parse_args()

    if args.rows < 1 or args.rows > 9_999_999_999 or args.requests < 1 or args.batch_size < 1:
        parser.error("rows, requests, and batch-size must be positive; rows must fit deterministic username format")
    if any(level < 1 for level in args.concurrency):
        parser.error("concurrency levels must be positive")
    if not args.database.replace("_", "").isalnum() or args.database.lower() == "username_checker":
        parser.error("database must be a safe identifier other than the development username_checker database")
    if shutil.which("mysql") is None:
        parser.error("mysql command-line client is required to seed the benchmark database")

    scenarios = ("repeated_existing", "repeated_unavailable", "unique_unavailable", "mixed")
    results = []
    run_started = time.perf_counter()
    with tempfile.TemporaryDirectory(prefix="username-checker-benchmark-") as temporary_directory:
        defaults_path = mysql_defaults_file(temporary_directory)
        if not args.skip_seed:
            seed_database(defaults_path, args.database, args.rows, args.batch_size)
        else:
            actual_rows = database_row_count(defaults_path, args.database)
            if actual_rows != args.rows:
                parser.error(f"benchmark table has {actual_rows} rows; expected {args.rows}")
        if args.seed_only:
            print(json.dumps({"seeded_rows": args.rows, "database": args.database}))
            return
        machine = runtime_metadata(defaults_path)
        for concurrency in args.concurrency:
            for scenario in scenarios:
                result = benchmark_case(
                    args.base_url,
                    scenario,
                    args.rows,
                    args.requests,
                    concurrency,
                    args.seed,
                    defaults_path,
                    args.database,
                )
                results.append(result)
                print(json.dumps(result, sort_keys=True))

    report = {
        "benchmark_dataset_rows": args.rows,
        "benchmark_database": args.database,
        "configuration": args.configuration,
        "runtime_metadata": machine,
        "benchmark_duration_seconds": round(time.perf_counter() - run_started, 3),
        "api_base_url": args.base_url,
        "requests_per_scenario_and_concurrency": args.requests,
        "seed": args.seed,
        "concurrency_levels": args.concurrency,
        "result_count": len(results),
        "results": results,
    }
    if args.output:
        with open(args.output, "w", encoding="utf-8") as output:
            json.dump(report, output, indent=2, sort_keys=True)
            output.write("\n")
    print(json.dumps({key: value for key, value in report.items() if key != "results"}, sort_keys=True))


if __name__ == "__main__":
    main()
