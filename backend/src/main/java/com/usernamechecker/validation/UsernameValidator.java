package com.usernamechecker.validation;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class UsernameValidator {
    private static final int MIN_LENGTH = 4;
    private static final int MAX_LENGTH = 16;
    private static final Pattern ASCII_ALPHANUMERIC = Pattern.compile("[A-Za-z0-9]+");

    public void validate(String username) {
        if (username == null || username.isBlank()) {
            throw new UsernameValidationException("Username must not be null or blank");
        }
        if (username.length() < MIN_LENGTH || username.length() > MAX_LENGTH) {
            throw new UsernameValidationException("Username must be between 4 and 16 characters");
        }
        if (!ASCII_ALPHANUMERIC.matcher(username).matches()) {
            throw new UsernameValidationException("Username may contain only ASCII English letters and digits");
        }
    }
}
