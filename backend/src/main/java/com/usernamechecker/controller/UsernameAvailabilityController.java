package com.usernamechecker.controller;

import com.usernamechecker.dto.UsernameAvailabilityResponse;
import com.usernamechecker.service.UsernameAvailabilityResult;
import com.usernamechecker.service.UsernameAvailabilityService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/api/v1/usernames")
public class UsernameAvailabilityController {
    private final UsernameAvailabilityService availabilityService;

    public UsernameAvailabilityController(UsernameAvailabilityService availabilityService) {
        this.availabilityService = availabilityService;
    }

    @GetMapping("/availability")
    public ResponseEntity<UsernameAvailabilityResponse> checkAvailability(
            @RequestParam("username") String username) {
        UsernameAvailabilityResult result = availabilityService.checkAvailability(username);
        return ResponseEntity.ok()
                .header("X-Username-Availability-Source", result.source().name())
                .header("X-Username-Cache-Status", result.cacheStatus().name())
                .header("X-Username-Bloom-Status", result.bloomStatus().name())
                .header("X-Username-Database-Queried", Boolean.toString(result.databaseQueried()))
                .header("X-Username-Backend-Latency-Ms", Double.toString(result.lookupDurationMs()))
                .body(new UsernameAvailabilityResponse(username, result.available()));
    }
}
