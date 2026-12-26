package com.taskmanager.orchestrator.project.dto.request;

import jakarta.validation.constraints.Pattern;

public record RoleRequest(@Pattern(regexp = "LEADER|MEMBER") String role) { }
