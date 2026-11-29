package com.usernamechecker.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.PARAMETER, ElementType.FIELD})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = UsernameFormatValidator.class)
public @interface ValidUsername {
    String message() default "Username must contain only ASCII letters, digits, or underscores and fit the configured length";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
