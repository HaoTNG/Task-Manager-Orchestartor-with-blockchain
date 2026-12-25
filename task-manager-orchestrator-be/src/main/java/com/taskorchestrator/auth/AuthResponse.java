package com.taskorchestrator.auth;

import com.taskorchestrator.user.UserResponse;
import java.time.Instant;

public record AuthResponse(
        String tokenType,
        String accessToken,
        Instant expiresAt,
        UserResponse user) {
}
