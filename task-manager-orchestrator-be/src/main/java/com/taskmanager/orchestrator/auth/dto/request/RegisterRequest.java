package com.taskmanager.orchestrator.auth.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Size(max = 50) String username,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 150) String fullname,
        @NotBlank @Size(min = 8, max = 72) String password,
        @Size(max = 32) String phoneNumber,
        @Size(max = 2000) String address) {
}
