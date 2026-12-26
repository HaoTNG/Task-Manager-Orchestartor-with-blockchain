package com.taskmanager.orchestrator.task.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record TaskStatusRequest(@NotBlank @Pattern(regexp = "BACKLOG|TODO|IN_PROGRESS|IN_REVIEW|DONE") String status) { }
