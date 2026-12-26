package com.taskmanager.orchestrator.audit.dto.response;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AuditResponse(UUID id, UUID projectId, UUID taskId, UUID actorId, String username,
							String eventType, String description, Map<String,Object> metadata, Instant occurredAt) { }
