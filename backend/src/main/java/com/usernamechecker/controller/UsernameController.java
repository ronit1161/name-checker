package com.usernamechecker.controller;

import com.usernamechecker.dto.UsernameCheckResponse;
import com.usernamechecker.service.UsernameService;
import com.usernamechecker.validation.ValidUsername;
import jakarta.validation.constraints.NotBlank;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/usernames")
public class UsernameController {
    private final UsernameService usernameService;

    public UsernameController(UsernameService usernameService) {
        this.usernameService = usernameService;
    }

    @GetMapping("/check")
    public UsernameCheckResponse check(@RequestParam @NotBlank @ValidUsername String username) {
        return usernameService.checkAvailability(username);
    }
}
