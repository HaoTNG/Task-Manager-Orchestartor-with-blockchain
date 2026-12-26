package com.taskmanager.orchestrator.task.dto.response;

import java.time.Instant;
import java.util.UUID;

public record TaskResponse(UUID id, UUID projectId, UUID parentTaskId, String title, String description,
						   String priority, String status, Instant deadline, Integer storyPoint,
						   UUID createdBy, Instant createdAt, Instant updatedAt) { }
