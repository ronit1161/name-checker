package com.usernamechecker.service;

import java.util.Map;
import java.util.concurrent.atomic.LongAdder;
import org.springframework.stereotype.Component;

@Component
public class AvailabilityMetrics {
    final LongAdder requests = new LongAdder();
    final LongAdder cacheHits = new LongAdder();
    final LongAdder cacheMisses = new LongAdder();
    final LongAdder redisErrors = new LongAdder();
    final LongAdder bloomPositive = new LongAdder();
    final LongAdder bloomNegative = new LongAdder();
    final LongAdder bloomFalsePositive = new LongAdder();
    final LongAdder mysqlQueries = new LongAdder();
    final LongAdder mysqlNanos = new LongAdder();
    final LongAdder responseNanos = new LongAdder();

    public Map<String, Long> snapshot() {
        return Map.of("requests", requests.sum(), "cacheHits", cacheHits.sum(),
                "cacheMisses", cacheMisses.sum(), "redisErrors", redisErrors.sum(),
                "bloomPositive", bloomPositive.sum(), "bloomNegative", bloomNegative.sum(),
                "bloomFalsePositive", bloomFalsePositive.sum(),
                "mysqlQueries", mysqlQueries.sum(), "mysqlLookupNanos", mysqlNanos.sum(),
                "responseNanos", responseNanos.sum());
    }
}
