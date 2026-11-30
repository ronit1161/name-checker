package com.usernamechecker.validation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class UsernameValidatorTest {
    private final UsernameValidator validator = new UsernameValidator();

    @Test
    void acceptsValidUsernames() {
        for (String username : new String[] {"roshani", "Roshani123", "ABC1234", "12345678"}) {
            assertDoesNotThrow(() -> validator.validate(username), username);
        }
    }

    @Test
    void rejectsNullBlankAndOutOfRangeUsernames() {
        String[] invalidUsernames = {null, "", " \t\n", "abc", "abcdefghijklmnopq"};

        for (String username : invalidUsernames) {
            assertThrows(UsernameValidationException.class, () -> validator.validate(username));
        }
    }

    @Test
    void rejectsWhitespacePunctuationAndUnicode() {
        String[] invalidUsernames = {
            "rosh ani", "roshani_", "roshani!", "rosé", "r\u043ecshani", "１２３４"
        };

        for (String username : invalidUsernames) {
            assertThrows(UsernameValidationException.class, () -> validator.validate(username));
        }
    }

    @Test
    void providesClearValidationErrors() {
        UsernameValidationException exception = assertThrows(
                UsernameValidationException.class, () -> validator.validate("abc"));

        assertEquals("Username must be between 4 and 16 characters", exception.getMessage());
    }
}
