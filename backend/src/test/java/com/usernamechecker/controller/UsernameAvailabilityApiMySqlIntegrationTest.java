package com.usernamechecker.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.usernamechecker.entity.Username;
import com.usernamechecker.repository.UsernameRepository;
import com.usernamechecker.service.UsernameAvailabilityCache;
import com.usernamechecker.service.UsernameBloomFilter;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MYSQL_TEST_URL", matches = ".+")
class UsernameAvailabilityApiMySqlIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UsernameRepository usernameRepository;

    @Autowired
    private UsernameBloomFilter bloomFilter;

    @Autowired
    private UsernameAvailabilityCache availabilityCache;

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> System.getenv("MYSQL_TEST_URL"));
        properties.add("spring.datasource.username", () -> System.getenv().getOrDefault("MYSQL_TEST_USERNAME", ""));
        properties.add("spring.datasource.password", () -> System.getenv().getOrDefault("MYSQL_TEST_PASSWORD", ""));
    }

    @Test
    void availabilityEndpointChecksNormalizedValueAndPreservesClientInput() throws Exception {
        String usernameValue = "api" + UUID.randomUUID().toString().replace("-", "").substring(0, 13);
        Username saved = usernameRepository.saveAndFlush(new Username(usernameValue));
        bloomFilter.add(usernameValue);
        availabilityCache.invalidate(usernameValue);
        try {
            mockMvc.perform(get("/api/v1/usernames/availability")
                            .param("username", usernameValue.toUpperCase(java.util.Locale.ROOT)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.username")
                            .value(usernameValue.toUpperCase(java.util.Locale.ROOT)))
                    .andExpect(jsonPath("$.available").value(false));
        } finally {
            availabilityCache.invalidate(usernameValue);
            usernameRepository.deleteById(saved.getId());
        }
    }
}
