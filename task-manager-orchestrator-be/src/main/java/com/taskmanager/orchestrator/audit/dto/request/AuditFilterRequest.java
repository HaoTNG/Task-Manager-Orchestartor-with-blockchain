package com.taskmanager.orchestrator.audit.dto.request;

import java.time.Instant;
import java.util.UUID;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record AuditFilterRequest(UUID actorId, String eventType, Instant from, Instant to,
                                 @Min(0) int page, @Min(1) @Max(100) int size) { }
