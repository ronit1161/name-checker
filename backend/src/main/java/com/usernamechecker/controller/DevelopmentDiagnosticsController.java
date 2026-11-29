package com.usernamechecker.controller;

import com.usernamechecker.service.AvailabilityMetrics;
import com.usernamechecker.service.UsernameBloomFilterService;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Profile("dev")
@RestController
@RequestMapping("/internal/diagnostics")
public class DevelopmentDiagnosticsController {
    private final AvailabilityMetrics metrics;
    private final UsernameBloomFilterService bloom;
    private final StringRedisTemplate redis;

    public DevelopmentDiagnosticsController(
            AvailabilityMetrics metrics, UsernameBloomFilterService bloom, StringRedisTemplate redis) {
        this.metrics = metrics;
        this.bloom = bloom;
        this.redis = redis;
    }

    @GetMapping
    public Map<String, Object> snapshot() {
        boolean redisConnected;
        try {
            redisConnected = "PONG".equalsIgnoreCase(
                    redis.execute((RedisCallback<String>) connection -> connection.ping()));
        } catch (RuntimeException exception) {
            redisConnected = false;
        }
        return Map.of("redisConnected", redisConnected,
                "bloomNegativeOptimizationEnabled", false,
                "availability", metrics.snapshot(),
                "bloomFilter", bloom.getConfigurationInformation());
    }
}
