package com.taskmanager.orchestrator.user.dto.request;

import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(@Size(min = 1, max = 150) String fullname,
                                   @Size(max = 32) String phoneNumber,
                                   @Size(max = 2000) String address) {
}
