package com.taskmanager.orchestrator.auth.dto.response;

import java.time.Instant;
import com.taskmanager.orchestrator.user.UserResponse;

public record AuthResponse(String accessToken, String tokenType, Instant expiresAt, UserResponse user) {
}
