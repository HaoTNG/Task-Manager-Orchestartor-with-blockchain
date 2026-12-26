package com.taskmanager.orchestrator.project.dto.request;

import jakarta.validation.constraints.NotBlank;

public record InvitationTokenRequest(@NotBlank String token) { }
