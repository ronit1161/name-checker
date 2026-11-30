package com.usernamechecker.repository;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.usernamechecker.entity.Username;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@EnabledIfEnvironmentVariable(named = "MYSQL_TEST_URL", matches = ".+")
class UsernameRepositoryMySqlIntegrationTest {
    @Autowired
    private UsernameRepository usernameRepository;

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> System.getenv("MYSQL_TEST_URL"));
        properties.add("spring.datasource.username", () -> System.getenv().getOrDefault("MYSQL_TEST_USERNAME", ""));
        properties.add("spring.datasource.password", () -> System.getenv().getOrDefault("MYSQL_TEST_PASSWORD", ""));
    }

    @Test
    void savesAndChecksUsernameAndDatabaseRejectsCaseInsensitiveDuplicate() {
        String usernameValue = "it" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        Username saved = usernameRepository.saveAndFlush(new Username(usernameValue));
        try {
            assertNotNull(saved.getCreatedAt());
            assertTrue(usernameRepository.existsByUsername(usernameValue));
            assertTrue(usernameRepository.existsByUsername(usernameValue.toUpperCase(Locale.ROOT)));
            assertThrows(DataIntegrityViolationException.class,
                    () -> usernameRepository.saveAndFlush(new Username(usernameValue.toUpperCase(Locale.ROOT))));
        } finally {
            usernameRepository.deleteById(saved.getId());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "abcdefghijklmnopq", "rosé", "rose name", "rose_name", "rose-name"})
    void databaseRejectsValuesOutsideTheUsernameRules(String invalidUsername) {
        assertThrows(DataIntegrityViolationException.class,
                () -> usernameRepository.saveAndFlush(new Username(invalidUsername)));
    }
}
