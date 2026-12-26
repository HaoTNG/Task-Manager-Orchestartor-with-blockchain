package com.taskmanager.orchestrator.project.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record MemberRequest(@NotBlank @Email @Size(max = 254) String email) { }
