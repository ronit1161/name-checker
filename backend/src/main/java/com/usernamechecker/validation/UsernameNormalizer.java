package com.usernamechecker.validation;

import java.util.Locale;
import org.springframework.stereotype.Component;

@Component
public class UsernameNormalizer {
    private final UsernameValidator validator;

    public UsernameNormalizer(UsernameValidator validator) {
        this.validator = validator;
    }

    public String normalize(String username) {
        validator.validate(username);
        return username.toLowerCase(Locale.ROOT);
    }
}
