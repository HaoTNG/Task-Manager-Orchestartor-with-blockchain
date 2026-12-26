package com.taskorchestrator.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.taskorchestrator.audit.AuditDtos.AuditEventResponse;
import com.taskorchestrator.audit.AuditDtos.AuditPage;
import com.taskorchestrator.common.ApiException;
import com.taskorchestrator.project.ProjectService;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AuditService {

    private static final int MAX_PAGE_SIZE = 100;
    private final JdbcTemplate jdbc;
    private final ProjectService projects;
    private final ObjectMapper mapper;

    public AuditService(JdbcTemplate jdbc, ProjectService projects, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.projects = projects;
        this.mapper = mapper;
    }

    public AuditPage list(UUID actorId, UUID projectId, UUID filterActorId, String eventType,
            Instant from, Instant to, int page, int size) {
        projects.getActiveProjectMemberRole(actorId, projectId);
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE", "Page must be >= 0 and size must be 1..100");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TIME_RANGE", "from must not be after to");
        }
        StringBuilder where = new StringBuilder(" WHERE project_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(projectId);
        if (filterActorId != null) {
            where.append(" AND actor_id = ?");
            args.add(filterActorId);
        }
        if (eventType != null && !eventType.isBlank()) {
            where.append(" AND event_type = ?");
            args.add(eventType.trim());
        }
        if (from != null) {
            where.append(" AND occurred_at >= ?");
            args.add(Timestamp.from(from));
        }
        if (to != null) {
            where.append(" AND occurred_at <= ?");
            args.add(Timestamp.from(to));
        }
        Long total = jdbc.queryForObject("SELECT count(*) FROM audit_events" + where, Long.class, args.toArray());
        args.add(size);
        args.add((long) page * size);
        List<AuditEventResponse> content = jdbc.query("""
                SELECT id, project_id, task_id, actor_id, event_type, description, metadata,
                       occurred_at FROM audit_events
                """ + where + " ORDER BY occurred_at DESC, id LIMIT ? OFFSET ?", (rs, row) -> {
            JsonNode metadata;
            try {
                metadata = mapper.readTree(rs.getString("metadata"));
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException("Stored audit metadata is not valid JSON", exception);
            }
            return new AuditEventResponse(rs.getObject("id", UUID.class), rs.getObject("project_id", UUID.class),
                    rs.getObject("task_id", UUID.class), rs.getObject("actor_id", UUID.class),
                    rs.getString("event_type"), rs.getString("description"), metadata,
                    rs.getTimestamp("occurred_at").toInstant());
        }, args.toArray());
        long count = total == null ? 0 : total;
        int totalPages = count == 0 ? 0 : (int) ((count + size - 1) / size);
        return new AuditPage(content, page, size, count, totalPages);
    }

}
