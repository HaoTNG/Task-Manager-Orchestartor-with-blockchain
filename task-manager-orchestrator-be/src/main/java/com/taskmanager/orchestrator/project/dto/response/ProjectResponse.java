package com.taskmanager.orchestrator.project.dto.response;

import java.time.Instant;
import java.util.UUID;

public record ProjectResponse(UUID id, String projectName, String description, String status, UUID createdBy,
                              Instant createdAt, Instant archivedAt) { }
