package com.usernamechecker.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class UsernameNormalizerTest {
    private final UsernameNormalizer normalizer = new UsernameNormalizer(new UsernameValidator());

    @Test
    void normalizesUppercaseAndMixedCaseToOneRepresentation() {
        assertEquals("roshani", normalizer.normalize("roshani"));
        assertEquals("roshani", normalizer.normalize("Roshani"));
        assertEquals("roshani", normalizer.normalize("ROSHANI"));
        assertEquals("abc1234", normalizer.normalize("AbC1234"));
    }

    @Test
    void rejectsInvalidInputInsteadOfTrimmingOrReplacingCharacters() {
        assertThrows(UsernameValidationException.class, () -> normalizer.normalize(" roshani"));
        assertThrows(UsernameValidationException.class, () -> normalizer.normalize("roshani "));
        assertThrows(UsernameValidationException.class, () -> normalizer.normalize("roshani_"));
    }
}
