package com.taskmanager.orchestrator.project.dto.response;

import java.time.Instant;
import java.util.UUID;

public record InvitationResponse(UUID id, String email, String role, String status, Instant expiresAt, String token) { }
