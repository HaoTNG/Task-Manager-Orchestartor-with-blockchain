package com.taskorchestrator.report;

import com.taskorchestrator.audit.AuditService;
import com.taskorchestrator.project.ProjectService;
import com.taskorchestrator.report.ReportDtos.ContributionReport;
import com.taskorchestrator.report.ReportDtos.DashboardResponse;
import com.taskorchestrator.report.ReportDtos.DashboardTask;
import com.taskorchestrator.report.ReportDtos.MemberContribution;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ReportService {

    private static final List<String> TASK_STATUSES = List.of("BACKLOG", "TODO", "IN_PROGRESS", "IN_REVIEW", "DONE");
    private static final int RECENT_ACTIVITY_LIMIT = 10;

    private final JdbcTemplate jdbc;
    private final ProjectService projects;
    private final AuditService audit;

    public ReportService(JdbcTemplate jdbc, ProjectService projects, AuditService audit) {
        this.jdbc = jdbc;
        this.projects = projects;
        this.audit = audit;
    }

    public DashboardResponse dashboard(UUID actorId, UUID projectId) {
        projects.getActiveProjectMemberRole(actorId, projectId);
        Map<String, Long> tasksByStatus = new LinkedHashMap<>();
        for (String status : TASK_STATUSES) {
            Long count = jdbc.queryForObject("""
                    SELECT count(*) FROM tasks
                    WHERE project_id = ? AND deleted_at IS NULL AND status = ?
                    """, Long.class, projectId, status);
            tasksByStatus.put(status, count == null ? 0 : count);
        }
        long totalTasks = tasksByStatus.values().stream().mapToLong(Long::longValue).sum();
        long openTasks = totalTasks - tasksByStatus.get("DONE");
        Instant now = Instant.now();
        long overdueTasks = jdbc.queryForObject("""
                SELECT count(*) FROM tasks
                WHERE project_id = ? AND deleted_at IS NULL AND status <> 'DONE' AND deadline < ?
                """, Long.class, projectId, Timestamp.from(now));
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Instant startOfToday = today.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant startOfTomorrow = today.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        List<DashboardTask> todayTasks = jdbc.query("""
                SELECT id, title, status, priority, deadline FROM tasks
                WHERE project_id = ? AND deleted_at IS NULL AND deadline >= ? AND deadline < ?
                ORDER BY CASE status WHEN 'IN_PROGRESS' THEN 0 WHEN 'TODO' THEN 1 ELSE 2 END,
                         deadline, title, id
                """, (rs, row) -> new DashboardTask(rs.getObject("id", UUID.class), rs.getString("title"),
                rs.getString("status"), rs.getString("priority"), instantOrNull(rs, "deadline")),
                projectId, Timestamp.from(startOfToday), Timestamp.from(startOfTomorrow));
        var recentActivity = audit.list(actorId, projectId, null, null, null, null, 0, RECENT_ACTIVITY_LIMIT).content();
        return new DashboardResponse(projectId, totalTasks, openTasks, overdueTasks, tasksByStatus,
                todayTasks, recentActivity);
    }

    public ContributionReport contributions(UUID actorId, UUID projectId) {
        projects.getActiveProjectMemberRole(actorId, projectId);
        List<MemberContribution> members = jdbc.query("""
                SELECT u.id AS user_id, u.username, u.fullname, m.project_role,
                       COALESCE(SUM(a.awarded_story_points), 0) AS awarded_story_points,
                       COUNT(DISTINCT CASE WHEN a.id IS NOT NULL THEN t.id END) AS completed_tasks
                FROM memberships m
                JOIN users u ON u.id = m.user_id
                LEFT JOIN tasks t ON t.project_id = m.project_id AND t.deleted_at IS NULL
                LEFT JOIN task_submissions s ON s.task_id = t.id AND s.approval_status = 'APPROVED'
                LEFT JOIN submission_contribution_awards a ON a.submission_id = s.id AND a.user_id = u.id
                WHERE m.project_id = ? AND m.membership_status = 'ACTIVE'
                GROUP BY u.id, u.username, u.fullname, m.project_role
                ORDER BY awarded_story_points DESC, u.fullname, u.id
                """, (rs, row) -> new MemberContribution(rs.getObject("user_id", UUID.class),
                rs.getString("username"), rs.getString("fullname"), rs.getString("project_role"),
                rs.getBigDecimal("awarded_story_points"), rs.getLong("completed_tasks")), projectId);
        BigDecimal total = members.stream().map(MemberContribution::awardedStoryPoints)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ContributionReport(total, members);
    }

    private static Instant instantOrNull(ResultSet rs, String column) throws SQLException {
        var timestamp = rs.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }
}
