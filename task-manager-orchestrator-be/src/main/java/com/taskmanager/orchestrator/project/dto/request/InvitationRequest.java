package com.taskmanager.orchestrator.project.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record InvitationRequest(@NotBlank @Email String email, @NotBlank @Pattern(regexp = "LEADER|MEMBER") String role) { }
