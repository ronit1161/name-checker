package com.usernamechecker.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class UsernameFormatValidator implements ConstraintValidator<ValidUsername, String> {
    private final int maxLength;

    public UsernameFormatValidator(@Value("${app.username.max-length:64}") int maxLength) {
        this.maxLength = Math.min(Math.max(maxLength, 1), 64);
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return value != null && value.length() <= maxLength && value.matches("[A-Za-z0-9_]+");
    }
}
