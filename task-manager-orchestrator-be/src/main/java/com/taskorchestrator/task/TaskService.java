package com.taskorchestrator.task;

import com.taskorchestrator.common.ApiException;
import com.taskorchestrator.project.ProjectDtos;
import com.taskorchestrator.project.ProjectService;
import com.taskorchestrator.task.TaskDtos.AssignMembersRequest;
import com.taskorchestrator.task.TaskDtos.AssignmentResponse;
import com.taskorchestrator.task.TaskDtos.CreateTaskRequest;
import com.taskorchestrator.task.TaskDtos.Priority;
import com.taskorchestrator.task.TaskDtos.Status;
import com.taskorchestrator.task.TaskDtos.TaskDetailsResponse;
import com.taskorchestrator.task.TaskDtos.TaskResponse;
import com.taskorchestrator.task.TaskDtos.UpdateTaskRequest;
import com.taskorchestrator.task.TaskDtos.UpdateTaskStatusRequest;
import com.taskorchestrator.user.UserService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@Transactional(readOnly = true)
public class TaskService {

    private static final List<Integer> STORY_POINTS = List.of(1, 2, 3, 5, 8, 13, 21);

    private final JdbcTemplate jdbc;
    private final ProjectService projects;
    private final UserService users;

    public TaskService(JdbcTemplate jdbc, ProjectService projects, UserService users) {
        this.jdbc = jdbc;
        this.projects = projects;
        this.users = users;
    }

    @Transactional
    public TaskResponse create(UUID actorId, UUID projectId, CreateTaskRequest request) {
        ProjectDtos.Role role = projects.requireActiveProjectMember(actorId, projectId);
        boolean subtask = request.parentTaskId() != null;
        if (!subtask && role != ProjectDtos.Role.LEADER) {
            throw forbidden("PROJECT_LEADER_REQUIRED", "Only a project leader can create a root task");
        }
        validateStoryPoint(request.storyPoint());
        if (subtask) {
            requireTaskInProject(request.parentTaskId(), projectId, false);
        }
        String title = request.title().trim();
        if (!StringUtils.hasText(title)) {
            throw badRequest("INVALID_TASK_TITLE", "Task title cannot be blank");
        }
        UUID taskId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO tasks (id, project_id, parent_task_id, title, description, priority,
                                   deadline, story_point, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, taskId, projectId, request.parentTaskId(), title, clean(request.description()),
                request.priority() == null ? Priority.MEDIUM.name() : request.priority().name(),
                request.deadline(), request.storyPoint(), actorId);
        return getTaskRow(taskId);
    }

    public List<TaskResponse> list(UUID actorId, UUID projectId, Status status, Priority priority,
            UUID assigneeId) {
        projects.getActiveProjectMemberRole(actorId, projectId);
        StringBuilder sql = new StringBuilder("""
                SELECT t.* FROM tasks t
                WHERE t.project_id = ? AND t.deleted_at IS NULL
                """);
        List<Object> args = new ArrayList<>();
        args.add(projectId);
        if (status != null) {
            sql.append(" AND t.status = ?");
            args.add(status.name());
        }
        if (priority != null) {
            sql.append(" AND t.priority = ?");
            args.add(priority.name());
        }
        if (assigneeId != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM task_assignments a WHERE a.task_id = t.id ")
                    .append("AND a.assigned_to = ? AND a.assignment_status = 'ACTIVE')");
            args.add(assigneeId);
        }
        sql.append(" ORDER BY t.created_at DESC, t.id");
        return jdbc.query(sql.toString(), TaskService::taskResponse, args.toArray());
    }

    public TaskDetailsResponse get(UUID actorId, UUID taskId) {
        TaskResponse task = requireTaskForMember(actorId, taskId);
        List<AssignmentResponse> assignments = jdbc.query("""
                SELECT id, assigned_to, assigned_by, acceptance_status, assignment_status,
                       assigned_at, accepted_at
                FROM task_assignments WHERE task_id = ? ORDER BY assigned_at, id
                """, TaskService::assignmentResponse, taskId);
        List<TaskResponse> subtasks = jdbc.query("""
                SELECT * FROM tasks WHERE parent_task_id = ? AND deleted_at IS NULL
                ORDER BY created_at, id
                """, TaskService::taskResponse, taskId);
        return new TaskDetailsResponse(task, assignments, subtasks);
    }

    @Transactional
    public TaskResponse update(UUID actorId, UUID taskId, UpdateTaskRequest request) {
        TaskResponse current = requireTaskForLeader(actorId, taskId);
        if (request.title() == null && request.description() == null && request.priority() == null
                && request.deadline() == null && !request.clearDeadline()
                && request.storyPoint() == null && !request.clearStoryPoint()) {
            throw badRequest("EMPTY_UPDATE", "At least one task field is required");
        }
        validateStoryPoint(request.storyPoint());
        String title = request.title() == null ? current.title() : request.title().trim();
        if (!StringUtils.hasText(title)) {
            throw badRequest("INVALID_TASK_TITLE", "Task title cannot be blank");
        }
        String description = request.description() == null ? current.description() : clean(request.description());
        Priority priority = request.priority() == null ? current.priority() : request.priority();
        var deadline = request.clearDeadline() ? null
                : request.deadline() == null ? current.deadline() : request.deadline();
        Integer storyPoint = request.clearStoryPoint() ? null
                : request.storyPoint() == null ? current.storyPoint() : request.storyPoint();
        jdbc.update("""
                UPDATE tasks SET title = ?, description = ?, priority = ?, deadline = ?, story_point = ?,
                                 updated_at = now(), version = version + 1
                WHERE id = ? AND deleted_at IS NULL
                """, title, description, priority.name(), deadline, storyPoint, taskId);
        return getTaskRow(taskId);
    }

    @Transactional
    public void delete(UUID actorId, UUID taskId) {
        requireTaskForLeader(actorId, taskId);
        jdbc.update("UPDATE tasks SET deleted_at = now(), updated_at = now(), version = version + 1 WHERE id = ?",
                taskId);
    }

    @Transactional
    public TaskResponse assign(UUID actorId, UUID taskId, AssignMembersRequest request) {
        TaskResponse task = requireTaskForLeader(actorId, taskId);
        for (UUID userId : request.userIds().stream().distinct().toList()) {
            users.requireActive(userId);
            projects.requireActiveProjectMember(userId, task.projectId());
            try {
                jdbc.update("""
                        INSERT INTO task_assignments (id, task_id, assigned_by, assigned_to)
                        VALUES (?, ?, ?, ?)
                        """, UUID.randomUUID(), taskId, actorId, userId);
            } catch (DuplicateKeyException exception) {
                throw conflict("ASSIGNMENT_EXISTS", "User already has an active assignment for this task");
            }
        }
        jdbc.update("UPDATE tasks SET updated_at = now(), version = version + 1 WHERE id = ?", taskId);
        return getTaskRow(taskId);
    }

    @Transactional
    public TaskResponse claim(UUID actorId, UUID taskId) {
        users.requireActive(actorId);
        TaskRow row = lockTask(taskId);
        projects.requireActiveProjectMember(actorId, row.projectId());
        if (row.status() != Status.BACKLOG) {
            throw conflict("TASK_NOT_CLAIMABLE", "Only a BACKLOG task can be claimed");
        }
        try {
            jdbc.update("""
                    INSERT INTO task_assignments (id, task_id, assigned_to, acceptance_status, accepted_at)
                    VALUES (?, ?, ?, 'ACCEPTED', now())
                    """, UUID.randomUUID(), taskId, actorId);
        } catch (DuplicateKeyException exception) {
            throw conflict("ASSIGNMENT_EXISTS", "User already has an active assignment for this task");
        }
        jdbc.update("""
                UPDATE tasks SET status = 'TODO', updated_at = now(), version = version + 1
                WHERE id = ? AND status = 'BACKLOG' AND deleted_at IS NULL
                """, taskId);
        return getTaskRow(taskId);
    }

    @Transactional
    public TaskResponse accept(UUID actorId, UUID taskId) {
        TaskRow row = lockTask(taskId);
        projects.requireActiveProjectMember(actorId, row.projectId());
        int updated = jdbc.update("""
                UPDATE task_assignments SET acceptance_status = 'ACCEPTED', accepted_at = now()
                WHERE task_id = ? AND assigned_to = ? AND assignment_status = 'ACTIVE'
                  AND acceptance_status = 'PENDING'
                """, taskId, actorId);
        if (updated == 0) {
            throw conflict("ASSIGNMENT_NOT_PENDING", "No pending assignment was found for this user");
        }
        if (row.status() == Status.BACKLOG) {
            jdbc.update("""
                    UPDATE tasks SET status = 'TODO', updated_at = now(), version = version + 1
                    WHERE id = ? AND status = 'BACKLOG' AND deleted_at IS NULL
                    """, taskId);
        }
        return getTaskRow(taskId);
    }

    @Transactional
    public TaskResponse updateStatus(UUID actorId, UUID taskId, UpdateTaskStatusRequest request) {
                TaskRow row = lockTask(taskId);
                ProjectDtos.Role role = projects.requireActiveProjectMember(actorId, row.projectId());
                TaskResponse current = getTaskRow(taskId);
                boolean assignedAndAccepted = jdbc.queryForObject("""
                                SELECT EXISTS (SELECT 1 FROM task_assignments
                                WHERE task_id = ? AND assigned_to = ? AND assignment_status = 'ACTIVE'
                                    AND acceptance_status = 'ACCEPTED')
                                """, Boolean.class, taskId, actorId);
        if (role != ProjectDtos.Role.LEADER && !Boolean.TRUE.equals(assignedAndAccepted)) {
            throw forbidden("ACCEPTED_ASSIGNMENT_REQUIRED", "An accepted active assignment is required");
        }
        boolean validTransition = (current.status() == Status.TODO && request.status() == Status.IN_PROGRESS)
                || (current.status() == Status.IN_PROGRESS && request.status() == Status.IN_REVIEW);
        if (!validTransition) {
            throw conflict("INVALID_TASK_TRANSITION", "Task status transition is not allowed");
        }
        jdbc.update("""
                UPDATE tasks SET status = ?, updated_at = now(), version = version + 1
                WHERE id = ? AND status = ? AND deleted_at IS NULL
                """, request.status().name(), taskId, current.status().name());
        return getTaskRow(taskId);
    }

    private TaskResponse requireTaskForMember(UUID actorId, UUID taskId) {
        users.requireActive(actorId);
        TaskRow row = findTask(taskId, false);
        projects.getActiveProjectMemberRole(actorId, row.projectId());
        return getTaskRow(taskId);
    }

    private TaskResponse requireTaskForLeader(UUID actorId, UUID taskId) {
        users.requireActive(actorId);
        TaskRow row = findTask(taskId, false);
        if (projects.requireActiveProjectMember(actorId, row.projectId()) != ProjectDtos.Role.LEADER) {
            throw forbidden("PROJECT_LEADER_REQUIRED", "An active project leader is required for this operation");
        }
        return getTaskRow(taskId);
    }

    private void requireTaskInProject(UUID taskId, UUID projectId, boolean lock) {
        TaskRow row = findTask(taskId, lock);
        if (!row.projectId().equals(projectId)) {
            throw notFound("TASK_NOT_FOUND", "Parent task was not found in this project");
        }
    }

    private TaskRow lockTask(UUID taskId) {
        return findTask(taskId, true);
    }

    private TaskRow findTask(UUID taskId, boolean lock) {
        String sql = "SELECT id, project_id, status FROM tasks WHERE id = ? AND deleted_at IS NULL"
                + (lock ? " FOR UPDATE" : "");
        List<TaskRow> rows = jdbc.query(sql, (rs, row) -> new TaskRow(rs.getObject("project_id", UUID.class),
                Status.valueOf(rs.getString("status"))), taskId);
        if (rows.isEmpty()) {
            throw notFound("TASK_NOT_FOUND", "Task was not found");
        }
        return rows.getFirst();
    }

    private TaskResponse getTaskRow(UUID taskId) {
        List<TaskResponse> rows = jdbc.query("SELECT * FROM tasks WHERE id = ? AND deleted_at IS NULL",
                TaskService::taskResponse, taskId);
        if (rows.isEmpty()) {
            throw notFound("TASK_NOT_FOUND", "Task was not found");
        }
        return rows.getFirst();
    }

    private static TaskResponse taskResponse(ResultSet rs, int row) throws SQLException {
        return new TaskResponse(rs.getObject("id", UUID.class), rs.getObject("project_id", UUID.class),
                rs.getObject("parent_task_id", UUID.class), rs.getString("title"), rs.getString("description"),
                Priority.valueOf(rs.getString("priority")), Status.valueOf(rs.getString("status")),
                rs.getTimestamp("deadline") == null ? null : rs.getTimestamp("deadline").toInstant(),
                (Integer) rs.getObject("story_point"), rs.getObject("created_by", UUID.class),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(),
                rs.getTimestamp("completed_at") == null ? null : rs.getTimestamp("completed_at").toInstant(),
                rs.getLong("version"));
    }

    private static AssignmentResponse assignmentResponse(ResultSet rs, int row) throws SQLException {
        return new AssignmentResponse(rs.getObject("id", UUID.class), rs.getObject("assigned_to", UUID.class),
                rs.getObject("assigned_by", UUID.class), rs.getString("acceptance_status"),
                rs.getString("assignment_status"), rs.getTimestamp("assigned_at").toInstant(),
                rs.getTimestamp("accepted_at") == null ? null : rs.getTimestamp("accepted_at").toInstant());
    }

    private static void validateStoryPoint(Integer storyPoint) {
        if (storyPoint != null && !STORY_POINTS.contains(storyPoint)) {
            throw badRequest("INVALID_STORY_POINT", "Story point must be one of 1, 2, 3, 5, 8, 13, or 21");
        }
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = value.trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    private static ApiException badRequest(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    private static ApiException forbidden(String code, String message) {
        return new ApiException(HttpStatus.FORBIDDEN, code, message);
    }

    private static ApiException notFound(String code, String message) {
        return new ApiException(HttpStatus.NOT_FOUND, code, message);
    }

    private record TaskRow(UUID projectId, Status status) {
    }
}