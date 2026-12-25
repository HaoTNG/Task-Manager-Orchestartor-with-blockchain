package com.taskorchestrator.audit;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AuditDtos {

    private AuditDtos() {
    }

    public record AuditEventResponse(UUID id, UUID projectId, UUID taskId, UUID actorId, String eventType,
            String description, JsonNode metadata, Instant occurredAt) {
    }

    public record AuditPage(List<AuditEventResponse> content, int page, int size, long totalElements,
            int totalPages) {
    }
}
