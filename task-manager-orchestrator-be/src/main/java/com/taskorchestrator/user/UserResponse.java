package com.taskorchestrator.user;

import java.time.Instant;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String username,
        String email,
        String fullname,
        String phoneNumber,
        String address,
        Instant createdAt,
        Instant updatedAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getEmail(), user.getFullname(),
                user.getPhoneNumber(), user.getAddress(), user.getCreatedAt(), user.getUpdatedAt());
    }
}
