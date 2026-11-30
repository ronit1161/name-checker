package com.usernamechecker.controller;

import com.usernamechecker.dto.UsernameRegistrationRequest;
import com.usernamechecker.dto.UsernameRegistrationResponse;
import com.usernamechecker.service.UserRegistrationService;
import com.usernamechecker.validation.UsernameValidationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
public class UserRegistrationController {
    private final UserRegistrationService registrationService;

    public UserRegistrationController(UserRegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    @PostMapping("/register")
    public ResponseEntity<UsernameRegistrationResponse> register(
            @RequestBody UsernameRegistrationRequest request) {
        if (request == null) {
            throw new UsernameValidationException("Username must not be null or blank");
        }
        registrationService.register(request.username());
        return ResponseEntity.status(HttpStatus.CREATED).body(new UsernameRegistrationResponse(
                request.username(), "Username registered successfully"));
    }
}
