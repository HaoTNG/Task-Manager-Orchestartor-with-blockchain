package com.taskorchestrator.notification;

import com.taskorchestrator.common.ApiException;
import com.taskorchestrator.notification.NotificationDtos.NotificationPage;
import com.taskorchestrator.notification.NotificationDtos.NotificationResponse;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class NotificationService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final long REMINDER_LEAD_SECONDS = 24 * 60 * 60;

    private final JdbcTemplate jdbc;
    private final boolean postgres;

    public NotificationService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        try (Connection connection = jdbc.getDataSource().getConnection()) {
            this.postgres = "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName());
        } catch (Exception exception) {
            throw new IllegalStateException("Could not determine database type for notification persistence", exception);
        }
    }

    public NotificationPage list(UUID userId, int page, int size, boolean unreadOnly) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE", "Page must be >= 0 and size must be 1..100");
        }
        String filter = unreadOnly ? " AND is_read = FALSE" : "";
        Long count = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ?" + filter,
                Long.class, userId);
        List<Object> args = new ArrayList<>();
        args.add(userId);
        args.add(size);
        args.add((long) page * size);
        List<NotificationResponse> content = jdbc.query("""
                SELECT id, project_id, task_id, type, title, content, is_read, created_at, read_at
                FROM notifications WHERE user_id = ?
                """ + filter + " ORDER BY created_at DESC, id LIMIT ? OFFSET ?",
                NotificationService::notificationResponse, args.toArray());
        long total = count == null ? 0 : count;
        int totalPages = total == 0 ? 0 : (int) ((total + size - 1) / size);
        return new NotificationPage(content, page, size, total, totalPages);
    }

    @Transactional
    public NotificationResponse markRead(UUID userId, UUID notificationId) {
        int updated = jdbc.update("""
                UPDATE notifications SET is_read = TRUE, read_at = COALESCE(read_at, now())
                WHERE id = ? AND user_id = ? AND is_read = FALSE
                """, notificationId, userId);
        if (updated == 0) {
            List<NotificationResponse> existing = jdbc.query("""
                    SELECT id, project_id, task_id, type, title, content, is_read, created_at, read_at
                    FROM notifications WHERE id = ? AND user_id = ?
                    """, NotificationService::notificationResponse, notificationId, userId);
            if (existing.isEmpty()) {
                throw new ApiException(HttpStatus.NOT_FOUND, "NOTIFICATION_NOT_FOUND", "Notification was not found");
            }
            return existing.getFirst();
        }
        return jdbc.queryForObject("""
                SELECT id, project_id, task_id, type, title, content, is_read, created_at, read_at
                FROM notifications WHERE id = ? AND user_id = ?
                """, NotificationService::notificationResponse, notificationId, userId);
    }

    @Transactional
    public int markAllRead(UUID userId) {
        return jdbc.update("""
                UPDATE notifications SET is_read = TRUE, read_at = now()
                WHERE user_id = ? AND is_read = FALSE
                """, userId);
    }

    @Transactional
    public void notifyUser(UUID userId, UUID projectId, UUID taskId, String type, String title,
            String content, String deduplicationKey) {
        String sql = """
                INSERT INTO notifications (id, user_id, project_id, task_id, type, title, content,
                                           deduplication_key)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """ + (postgres ? " ON CONFLICT (deduplication_key) DO NOTHING" : "");
        try {
            jdbc.update(sql, UUID.randomUUID(), userId, projectId, taskId, type, title, content, deduplicationKey);
        } catch (DuplicateKeyException exception) {
            if (postgres) {
                throw exception;
            }
            // H2 has no ON CONFLICT support; its duplicate-key statement can be safely ignored in tests.
        }
    }

    @Scheduled(fixedDelayString = "${app.notifications.reminder-scan-interval-ms:60000}")
    @Transactional
    public void processDeadlineReminders() {
        Instant now = Instant.now();
        List<ReminderCandidate> candidates = jdbc.query("""
                SELECT t.id AS task_id, t.project_id, t.title, a.assigned_to, t.deadline
                FROM tasks t JOIN task_assignments a ON a.task_id = t.id
                 JOIN memberships m ON m.project_id = t.project_id AND m.user_id = a.assigned_to
                     AND m.membership_status = 'ACTIVE'
                 JOIN users u ON u.id = a.assigned_to AND u.is_active = TRUE
                WHERE t.deleted_at IS NULL AND t.status <> 'DONE' AND t.deadline > ?
                  AND a.assignment_status = 'ACTIVE'
                ORDER BY t.deadline, t.id, a.assigned_to
                """, (rs, row) -> new ReminderCandidate(rs.getObject("task_id", UUID.class),
                rs.getObject("project_id", UUID.class), rs.getString("title"),
                rs.getObject("assigned_to", UUID.class), rs.getTimestamp("deadline").toInstant()), Timestamp.from(now));
        for (ReminderCandidate candidate : candidates) {
            Instant reminderAt = candidate.deadline().minusSeconds(REMINDER_LEAD_SECONDS);
            String sql = """
                    INSERT INTO task_deadline_reminders (id, task_id, user_id, deadline_at, reminder_at)
                    VALUES (?, ?, ?, ?, ?)
                    """ + (postgres ? " ON CONFLICT (task_id, user_id, deadline_at) DO NOTHING" : "");
            try {
                jdbc.update(sql, UUID.randomUUID(), candidate.taskId(), candidate.userId(),
                    Timestamp.from(candidate.deadline()), Timestamp.from(reminderAt));
            } catch (DuplicateKeyException exception) {
                if (postgres) {
                    throw exception;
                }
                // H2 has no ON CONFLICT support; its duplicate-key statement can be safely ignored in tests.
            }
        }

        List<DueReminder> due = jdbc.query("""
                SELECT r.id, r.task_id, r.user_id, r.deadline_at, t.project_id, t.title
                FROM task_deadline_reminders r
                JOIN tasks t ON t.id = r.task_id AND t.deadline = r.deadline_at
                JOIN task_assignments a ON a.task_id = r.task_id AND a.assigned_to = r.user_id
                     AND a.assignment_status = 'ACTIVE'
                 JOIN memberships m ON m.project_id = t.project_id AND m.user_id = r.user_id
                     AND m.membership_status = 'ACTIVE'
                 JOIN users u ON u.id = r.user_id AND u.is_active = TRUE
                WHERE r.sent_at IS NULL AND r.reminder_at <= ? AND r.deadline_at > ?
                  AND t.deleted_at IS NULL AND t.status <> 'DONE'
                ORDER BY r.reminder_at, r.id
                """, (rs, row) -> new DueReminder(rs.getObject("id", UUID.class),
                rs.getObject("task_id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getTimestamp("deadline_at").toInstant(), rs.getObject("project_id", UUID.class),
                rs.getString("title")), Timestamp.from(now), Timestamp.from(now));
        for (DueReminder reminder : due) {
            String key = "DEADLINE_REMINDER:" + reminder.taskId() + ":" + reminder.userId() + ":"
                    + reminder.deadline().toEpochMilli();
            notifyUser(reminder.userId(), reminder.projectId(), reminder.taskId(), "DEADLINE_REMINDER",
                    "Task deadline in 24 hours", "Task '%s' is due within 24 hours.".formatted(reminder.title()), key);
            jdbc.update("UPDATE task_deadline_reminders SET sent_at = ? WHERE id = ? AND sent_at IS NULL",
                    Timestamp.from(now), reminder.id());
        }

        jdbc.update("""
                UPDATE task_deadline_reminders r SET sent_at = ?
                WHERE r.sent_at IS NULL AND (r.deadline_at <= ? OR NOT EXISTS (
                    SELECT 1 FROM tasks t JOIN task_assignments a ON a.task_id = t.id
                    JOIN memberships m ON m.project_id = t.project_id AND m.user_id = a.assigned_to
                        AND m.membership_status = 'ACTIVE'
                    JOIN users u ON u.id = a.assigned_to AND u.is_active = TRUE
                    WHERE t.id = r.task_id AND t.deadline = r.deadline_at AND t.deleted_at IS NULL
                      AND t.status <> 'DONE' AND a.assigned_to = r.user_id AND a.assignment_status = 'ACTIVE'
                ))
                """, Timestamp.from(now), Timestamp.from(now));
    }

    private static NotificationResponse notificationResponse(ResultSet rs, int row) throws SQLException {
        return new NotificationResponse(rs.getObject("id", UUID.class), rs.getObject("project_id", UUID.class),
                rs.getObject("task_id", UUID.class), rs.getString("type"), rs.getString("title"),
                rs.getString("content"), rs.getBoolean("is_read"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("read_at") == null ? null : rs.getTimestamp("read_at").toInstant());
    }

    private record ReminderCandidate(UUID taskId, UUID projectId, String title, UUID userId, Instant deadline) {
    }

    private record DueReminder(UUID id, UUID taskId, UUID userId, Instant deadline, UUID projectId, String title) {
    }
}
