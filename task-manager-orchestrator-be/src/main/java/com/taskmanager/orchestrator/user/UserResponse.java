package com.taskmanager.orchestrator.user;

import java.time.Instant;
import java.util.UUID;

public record UserResponse(UUID id, String username, String email, String fullname,
                           String phoneNumber, String address, Instant createdAt) {
}
