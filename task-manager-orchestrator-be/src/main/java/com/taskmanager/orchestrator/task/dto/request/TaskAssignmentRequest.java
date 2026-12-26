package com.taskmanager.orchestrator.task.dto.request;

import java.util.List;
import java.util.UUID;
import jakarta.validation.constraints.NotEmpty;

public record TaskAssignmentRequest(@NotEmpty List<UUID> assigneeIds) { }
