package com.usernamechecker.exception;

import com.usernamechecker.dto.ApiErrorResponse;
import com.usernamechecker.dto.UsernameRegistrationConflictResponse;
import com.usernamechecker.validation.UsernameValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(UsernameValidationException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidUsername(UsernameValidationException exception) {
        return ResponseEntity.badRequest().body(new ApiErrorResponse(
                "INVALID_USERNAME", "Username must contain 4 to 16 ASCII letters or digits."));
    }

    @ExceptionHandler(UsernameAlreadyRegisteredException.class)
    public ResponseEntity<UsernameRegistrationConflictResponse> handleDuplicateUsername(
            UsernameAlreadyRegisteredException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new UsernameRegistrationConflictResponse("Username is already taken"));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidRequest(HttpMessageNotReadableException exception) {
        return ResponseEntity.badRequest().body(new ApiErrorResponse(
                "INVALID_REQUEST", "A valid JSON request body is required."));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingParameter(
            MissingServletRequestParameterException exception) {
        return ResponseEntity.badRequest().body(new ApiErrorResponse(
                "MISSING_PARAMETER", "Required query parameter 'username' is missing."));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpectedException(Exception exception) {
        logger.error("Unexpected error while checking username availability", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new ApiErrorResponse(
                "INTERNAL_SERVER_ERROR", "An unexpected server error occurred."));
    }
}
