package com.usernamechecker.validation;

public class UsernameValidationException extends IllegalArgumentException {
    public UsernameValidationException(String message) {
        super(message);
    }
}
