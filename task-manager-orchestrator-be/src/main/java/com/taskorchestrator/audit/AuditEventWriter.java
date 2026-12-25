package com.taskorchestrator.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import java.sql.Connection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class AuditEventWriter {

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final boolean postgres;

    public AuditEventWriter(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        try (Connection connection = jdbc.getDataSource().getConnection()) {
            this.postgres = "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName());
        } catch (Exception exception) {
            throw new IllegalStateException("Could not determine database type for audit metadata", exception);
        }
    }

    public void record(UUID projectId, UUID taskId, UUID actorId, String eventType, String description,
            Map<String, ?> metadata) {
        final String json;
        try {
            json = mapper.writeValueAsString(metadata == null ? Map.of() : metadata);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Audit metadata could not be serialized", exception);
        }
        String metadataValue = postgres ? "CAST(? AS JSONB)" : "?";
        jdbc.update("""
                INSERT INTO audit_events (id, project_id, task_id, actor_id, event_type, description, metadata)
                VALUES (?, ?, ?, ?, ?, ?, %s)
                """.formatted(metadataValue), UUID.randomUUID(), projectId, taskId, actorId, eventType, description,
                json);
    }
}
