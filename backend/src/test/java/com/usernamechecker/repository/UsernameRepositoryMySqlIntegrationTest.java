package com.usernamechecker.repository;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import com.usernamechecker.service.UsernameService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@EnabledIfEnvironmentVariable(named = "DB_TEST_URL", matches = ".+")
class UsernameRepositoryMySqlIntegrationTest {
    private static final String CASE_SUFFIX = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    private static final List<String> USERNAMES = List.of(
            "CaseAudit" + CASE_SUFFIX,
            "caseaudit" + CASE_SUFFIX,
            "CASEAUDIT" + CASE_SUFFIX);

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UsernameRepository usernameRepository;

    @Autowired
    private UsernameService usernameService;

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("DB_TEST_URL"));
        registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("DB_TEST_USERNAME", "root"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("DB_TEST_PASSWORD", ""));
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @BeforeEach
    void insertCaseVariants() {
        for (String username : USERNAMES) {
            jdbcTemplate.update("INSERT INTO usernames (username) VALUES (?)", username);
        }
    }

    @AfterEach
    void removeCaseVariants() {
        for (String username : USERNAMES) {
            jdbcTemplate.update("DELETE FROM usernames WHERE username = ?", username);
        }
    }

    @Test
    void exactLookupFindsEachCaseVariantAndDoesNotFoldCase() {
        for (String username : USERNAMES) {
            assertTrue(usernameRepository.existsByUsername(username), "expected exact case match for " + username);
        }
        assertFalse(usernameRepository.existsByUsername("CaSeAudit" + CASE_SUFFIX));
    }

    @Test
    void serviceStillChecksMySqlWhenRedisIsUnavailableOrCacheMisses() {
        assertFalse(usernameService.checkAvailability(USERNAMES.get(0)).available());
    }
}
