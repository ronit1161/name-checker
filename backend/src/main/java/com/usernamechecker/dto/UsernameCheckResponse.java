package com.usernamechecker.dto;

public record UsernameCheckResponse(
        String username,
        boolean available,
        String message,
        double responseTimeMs) {
}
