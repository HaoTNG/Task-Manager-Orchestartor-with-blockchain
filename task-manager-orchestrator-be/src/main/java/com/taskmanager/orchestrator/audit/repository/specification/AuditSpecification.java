package com.taskmanager.orchestrator.audit.repository.specification;

import java.time.Instant;
import java.util.UUID;

public record AuditSpecification(UUID actorId, String eventType, Instant from, Instant to) { }
