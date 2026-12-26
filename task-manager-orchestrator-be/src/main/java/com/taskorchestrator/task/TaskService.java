package com.taskorchestrator.task;

import com.taskorchestrator.common.ApiException;
import com.taskorchestrator.audit.AuditEventWriter;
import com.taskorchestrator.project.ProjectDtos;
import com.taskorchestrator.project.ProjectService;
import com.taskorchestrator.task.TaskDtos.AssignMembersRequest;
import com.taskorchestrator.task.TaskDtos.AssignmentResponse;
import com.taskorchestrator.task.TaskDtos.AttachmentResponse;
import com.taskorchestrator.task.TaskDtos.CommentResponse;
import com.taskorchestrator.task.TaskDtos.ContributionAwardResponse;
import com.taskorchestrator.task.TaskDtos.CreateCommentRequest;
import com.taskorchestrator.task.TaskDtos.CreateLabelRequest;
import com.taskorchestrator.task.TaskDtos.LabelResponse;
import com.taskorchestrator.task.TaskDtos.CreateTaskRequest;
import com.taskorchestrator.task.TaskDtos.CreateSubmissionRequest;
import com.taskorchestrator.task.TaskDtos.Priority;
import com.taskorchestrator.task.TaskDtos.ReviewSubmissionRequest;
import com.taskorchestrator.task.TaskDtos.Status;
import com.taskorchestrator.task.TaskDtos.SubmissionResponse;
import com.taskorchestrator.task.TaskDtos.TaskDetailsResponse;
import com.taskorchestrator.task.TaskDtos.TaskResponse;
import com.taskorchestrator.task.TaskDtos.UpdateTaskRequest;
import com.taskorchestrator.task.TaskDtos.UpdateTaskStatusRequest;
import com.taskorchestrator.notification.NotificationService;
import com.taskorchestrator.storage.StorageService;
import com.taskorchestrator.user.UserService;
import java.io.IOException;
import java.nio.file.Files;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional(readOnly = true)
public class TaskService {

    private static final List<Integer> STORY_POINTS = List.of(1, 2, 3, 5, 8, 13, 21);

    private final JdbcTemplate jdbc;
    private final ProjectService projects;
    private final UserService users;
    private final AuditEventWriter audit;
    private final StorageService storage;
    private final NotificationService notifications;

    public TaskService(JdbcTemplate jdbc, ProjectService projects, UserService users, AuditEventWriter audit,
            StorageService storage, NotificationService notifications) {
        this.jdbc = jdbc;
        this.projects = projects;
        this.users = users;
        this.audit = audit;
        this.storage = storage;
        this.notifications = notifications;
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
                timestamp(request.deadline()), request.storyPoint(), actorId);
            audit.record(projectId, taskId, actorId, "TASK_CREATED", "Created task: " + title,
                Map.of("title", title, "parentTaskId", request.parentTaskId() == null ? "" : request.parentTaskId()));
        return getTaskRow(taskId);
    }

    public List<TaskResponse> list(UUID actorId, UUID projectId, Status status, Priority priority,
            UUID assigneeId, UUID labelId) {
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
        if (labelId != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM task_labels tl JOIN labels l ON l.id = tl.label_id ")
                    .append("WHERE tl.task_id = t.id AND l.id = ? AND l.project_id = t.project_id)");
            args.add(labelId);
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
        List<SubmissionResponse> submissions = listSubmissions(taskId);
        List<CommentResponse> comments = listComments(taskId);
        List<LabelResponse> labels = listTaskLabels(taskId);
        List<AttachmentResponse> attachments = listTaskAttachments(taskId);
        return new TaskDetailsResponse(task, assignments, subtasks, submissions, comments, labels, attachments);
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
                """, title, description, priority.name(), timestamp(deadline), storyPoint, taskId);
            audit.record(current.projectId(), taskId, actorId, "TASK_UPDATED", "Updated task: " + title,
                Map.of("title", title));
        return getTaskRow(taskId);
    }

    @Transactional
    public void delete(UUID actorId, UUID taskId) {
        TaskResponse task = requireTaskForLeader(actorId, taskId);
        jdbc.update("UPDATE tasks SET deleted_at = now(), updated_at = now(), version = version + 1 WHERE id = ?",
                taskId);
        audit.record(task.projectId(), taskId, actorId, "TASK_DELETED", "Deleted task: " + task.title(), Map.of());
    }

    @Transactional
    public TaskResponse assign(UUID actorId, UUID taskId, AssignMembersRequest request) {
        TaskResponse task = requireTaskForLeader(actorId, taskId);
        for (UUID userId : request.userIds().stream().distinct().toList()) {
            users.requireActive(userId);
            projects.requireActiveProjectMember(userId, task.projectId());
            try {
                UUID assignmentId = UUID.randomUUID();
                jdbc.update("""
                        INSERT INTO task_assignments (id, task_id, assigned_by, assigned_to)
                        VALUES (?, ?, ?, ?)
                        """, assignmentId, taskId, actorId, userId);
                notifications.notifyUser(userId, task.projectId(), taskId, "TASK_ASSIGNED", "Task assigned to you",
                        "You were assigned to task '%s'.".formatted(task.title()), "TASK_ASSIGNED:" + assignmentId);
            } catch (DuplicateKeyException exception) {
                throw conflict("ASSIGNMENT_EXISTS", "User already has an active assignment for this task");
            }
        }
        jdbc.update("UPDATE tasks SET updated_at = now(), version = version + 1 WHERE id = ?", taskId);
        audit.record(task.projectId(), taskId, actorId, "TASK_ASSIGNED", "Assigned task members",
            Map.of("userIds", request.userIds().stream().map(UUID::toString).toList()));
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
            audit.record(row.projectId(), taskId, actorId, "TASK_CLAIMED", "Claimed task from backlog", Map.of());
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
        audit.record(row.projectId(), taskId, actorId, "TASK_ASSIGNMENT_ACCEPTED", "Accepted task assignment",
            Map.of());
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
        audit.record(row.projectId(), taskId, actorId, "TASK_STATUS_CHANGED", "Changed task status",
                Map.of("from", current.status().name(), "to", request.status().name()));
        return getTaskRow(taskId);
    }

    @Transactional
    public SubmissionResponse submit(UUID actorId, UUID taskId, CreateSubmissionRequest request) {
        users.requireActive(actorId);
        TaskRow task = lockTask(taskId);
        projects.requireActiveProjectMember(actorId, task.projectId());
        if (task.status() != Status.IN_REVIEW) {
            throw conflict("TASK_NOT_IN_REVIEW", "Task must be IN_REVIEW before submitting results");
        }
        boolean acceptedAssignment = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM task_assignments
                WHERE task_id = ? AND assigned_to = ? AND assignment_status = 'ACTIVE'
                  AND acceptance_status = 'ACCEPTED')
                """, Boolean.class, taskId, actorId);
        if (!Boolean.TRUE.equals(acceptedAssignment)) {
            throw forbidden("ACCEPTED_ASSIGNMENT_REQUIRED", "An accepted active assignment is required to submit");
        }
        Boolean pendingSubmission = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM task_submissions
                WHERE task_id = ? AND approval_status = 'PENDING')
                """, Boolean.class, taskId);
        if (Boolean.TRUE.equals(pendingSubmission)) {
            throw conflict("SUBMISSION_PENDING", "A pending submission already exists for this task");
        }
        UUID submissionId = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO task_submissions (id, task_id, submitted_by, result_description)
                    VALUES (?, ?, ?, ?)
                    """, submissionId, taskId, actorId, clean(request.resultDescription()));
        } catch (DuplicateKeyException exception) {
            throw conflict("SUBMISSION_PENDING", "A pending submission already exists for this task");
        }
        audit.record(task.projectId(), taskId, actorId, "SUBMISSION_CREATED", "Submitted task result",
            Map.of("submissionId", submissionId.toString()));
        return getSubmission(submissionId);
    }

    @Transactional
    public SubmissionResponse review(UUID actorId, UUID submissionId, ReviewSubmissionRequest request) {
        users.requireActive(actorId);
        SubmissionTask submissionTask = findSubmissionTask(submissionId);
        TaskRow task = lockTask(submissionTask.taskId());
        ProjectDtos.Role role = projects.requireActiveProjectMember(actorId, task.projectId());
        if (role != ProjectDtos.Role.LEADER) {
            throw forbidden("PROJECT_LEADER_REQUIRED", "An active project leader is required to review submissions");
        }
        SubmissionState submission = findSubmissionState(submissionId, true);
        if (!"PENDING".equals(submission.status())) {
            throw conflict("SUBMISSION_ALREADY_REVIEWED", "Submission has already been reviewed");
        }
        if (task.status() != Status.IN_REVIEW) {
            throw conflict("TASK_NOT_IN_REVIEW", "Task must be IN_REVIEW to review a submission");
        }
        boolean approved = request.approved();
        String reviewComment = clean(request.reviewComment());
        if (!approved && !StringUtils.hasText(reviewComment)) {
            throw badRequest("REJECTION_REASON_REQUIRED", "A reason is required when rejecting a submission");
        }

        int reviewed = jdbc.update("""
                UPDATE task_submissions
                SET approval_status = ?, reviewed_by = ?, review_comment = ?, reviewed_at = now()
                WHERE id = ? AND approval_status = 'PENDING'
                """, approved ? "APPROVED" : "REJECTED", actorId, reviewComment, submissionId);
        if (reviewed == 0) {
            throw conflict("SUBMISSION_ALREADY_REVIEWED", "Submission has already been reviewed");
        }
        TaskResponse taskDetails = getTaskRow(submissionTask.taskId());
        List<UUID> recipients = jdbc.query("""
                SELECT a.assigned_to FROM task_assignments a
                JOIN memberships m ON m.user_id = a.assigned_to AND m.project_id = ?
                JOIN users u ON u.id = a.assigned_to AND u.is_active = TRUE
                WHERE a.task_id = ? AND a.assignment_status = 'ACTIVE' AND m.membership_status = 'ACTIVE'
                ORDER BY a.assigned_to
                """, (rs, row) -> rs.getObject(1, UUID.class), task.projectId(), submissionTask.taskId());
        for (UUID recipient : recipients) {
            String type = approved ? "SUBMISSION_APPROVED" : "SUBMISSION_REJECTED";
            String title = approved ? "Task submission approved" : "Task submission rejected";
            String content = approved
                    ? "Your submission for task '%s' was approved.".formatted(taskDetails.title())
                    : "Your submission for task '%s' was rejected: %s".formatted(taskDetails.title(), reviewComment);
            notifications.notifyUser(recipient, task.projectId(), submissionTask.taskId(), type, title, content,
                    type + ":" + submissionId + ":" + recipient);
        }
        if (approved) {
            awardStoryPoints(submissionId, submissionTask.taskId());
            jdbc.update("""
                    UPDATE tasks SET status = 'DONE', completed_at = now(), updated_at = now(), version = version + 1
                    WHERE id = ? AND status = 'IN_REVIEW'
                    """, submissionTask.taskId());
        } else {
            jdbc.update("""
                    UPDATE tasks SET status = 'IN_PROGRESS', updated_at = now(), version = version + 1
                    WHERE id = ? AND status = 'IN_REVIEW'
                    """, submissionTask.taskId());
        }
                audit.record(task.projectId(), submissionTask.taskId(), actorId,
                    approved ? "SUBMISSION_APPROVED" : "SUBMISSION_REJECTED",
                    approved ? "Approved task submission" : "Rejected task submission",
                    Map.of("submissionId", submissionId.toString()));
        return getSubmission(submissionId);
    }

    @Transactional
    public CommentResponse addComment(UUID actorId, UUID taskId, CreateCommentRequest request) {
        TaskResponse task = requireTaskForActiveProjectMember(actorId, taskId);
        String content = request.content().trim();
        if (!StringUtils.hasText(content)) {
            throw badRequest("INVALID_COMMENT", "Comment content cannot be blank");
        }
        UUID commentId = UUID.randomUUID();
        jdbc.update("INSERT INTO task_comments (id, task_id, user_id, content) VALUES (?, ?, ?, ?)",
                commentId, taskId, actorId, content);
        audit.record(task.projectId(), taskId, actorId, "TASK_COMMENTED", "Added a task comment", Map.of());
        return findComment(commentId);
    }

    @Transactional
    public LabelResponse createLabel(UUID actorId, UUID projectId, CreateLabelRequest request) {
        projects.requireActiveProjectMember(actorId, projectId);
        String name = request.name().trim();
        String color = clean(request.color());
        if (!StringUtils.hasText(name)) {
            throw badRequest("INVALID_LABEL_NAME", "Label name cannot be blank");
        }
        if (color != null && !color.matches("#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{4}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})|[a-zA-Z]{1,16}")) {
            throw badRequest("INVALID_LABEL_COLOR", "Label color must be a hex color or a simple color name");
        }
        UUID labelId = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO labels (id, project_id, name, color) VALUES (?, ?, ?, ?)",
                    labelId, projectId, name, color);
        } catch (DuplicateKeyException exception) {
            throw conflict("LABEL_EXISTS", "A label with this name already exists in the project");
        }
        audit.record(projectId, null, actorId, "LABEL_CREATED", "Created label: " + name,
                Map.of("labelId", labelId.toString(), "name", name));
        return findLabel(labelId);
    }

    public List<LabelResponse> listLabels(UUID actorId, UUID projectId) {
        projects.getActiveProjectMemberRole(actorId, projectId);
        return jdbc.query("""
                SELECT id, project_id, name, color, created_at FROM labels WHERE project_id = ?
                ORDER BY lower(name), id
                """, TaskService::labelResponse, projectId);
    }

    @Transactional
    public void addLabel(UUID actorId, UUID taskId, UUID labelId) {
        TaskResponse task = requireTaskForActiveProjectMember(actorId, taskId);
        LabelResponse label = findLabel(labelId);
        if (!task.projectId().equals(label.projectId())) {
            throw notFound("LABEL_NOT_FOUND", "Label was not found in this project");
        }
        try {
            jdbc.update("INSERT INTO task_labels (task_id, label_id) VALUES (?, ?)", taskId, labelId);
        } catch (DuplicateKeyException exception) {
            throw conflict("LABEL_ALREADY_ATTACHED", "Label is already attached to this task");
        }
        audit.record(task.projectId(), taskId, actorId, "TASK_LABEL_ADDED", "Added label: " + label.name(),
                Map.of("labelId", labelId.toString()));
    }

    @Transactional
    public void removeLabel(UUID actorId, UUID taskId, UUID labelId) {
        TaskResponse task = requireTaskForActiveProjectMember(actorId, taskId);
        int removed = jdbc.update("""
                DELETE FROM task_labels WHERE task_id = ? AND label_id = ? AND EXISTS (
                    SELECT 1 FROM labels WHERE id = ? AND project_id = ?)
                """, taskId, labelId, labelId, task.projectId());
        if (removed == 0) {
            throw notFound("TASK_LABEL_NOT_FOUND", "Label association was not found");
        }
        audit.record(task.projectId(), taskId, actorId, "TASK_LABEL_REMOVED", "Removed label from task",
                Map.of("labelId", labelId.toString()));
    }

    @Transactional
    public AttachmentResponse uploadTaskAttachment(UUID actorId, UUID taskId, MultipartFile file) {
        TaskResponse task = requireTaskForActiveProjectMember(actorId, taskId);
        AttachmentResponse attachment = storeAttachment(actorId, taskId, null, file);
        audit.record(task.projectId(), taskId, actorId, "TASK_ATTACHMENT_UPLOADED", "Uploaded task attachment",
                Map.of("attachmentId", attachment.id().toString(), "fileName", attachment.fileName()));
        return attachment;
    }

    @Transactional
    public AttachmentResponse uploadSubmissionAttachment(UUID actorId, UUID submissionId, MultipartFile file) {
        SubmissionTask submission = findSubmissionTask(submissionId);
        TaskResponse task = requireTaskForActiveProjectMember(actorId, submission.taskId());
        UUID submitter = jdbc.queryForObject("SELECT submitted_by FROM task_submissions WHERE id = ?",
                UUID.class, submissionId);
        if (!actorId.equals(submitter)) {
            throw forbidden("SUBMISSION_OWNER_REQUIRED", "Only the submission author can upload its attachments");
        }
        AttachmentResponse attachment = storeAttachment(actorId, null, submissionId, file);
        audit.record(task.projectId(), submission.taskId(), actorId, "SUBMISSION_ATTACHMENT_UPLOADED",
                "Uploaded submission attachment", Map.of("attachmentId", attachment.id().toString(),
                        "submissionId", submissionId.toString()));
        return attachment;
    }

    public AttachmentDownload downloadAttachment(UUID actorId, UUID attachmentId) {
        List<AttachmentRow> rows = jdbc.query("""
                SELECT id, task_id, submission_id, file_name, content_type, file_size, uploaded_by, uploaded_at,
                       storage_key FROM attachments WHERE id = ?
                """, (rs, row) -> new AttachmentRow(rs.getObject("id", UUID.class),
                rs.getObject("task_id", UUID.class), rs.getObject("submission_id", UUID.class),
                rs.getString("file_name"), rs.getString("content_type"), rs.getLong("file_size"),
                rs.getObject("uploaded_by", UUID.class), rs.getTimestamp("uploaded_at").toInstant(),
                rs.getString("storage_key")), attachmentId);
        if (rows.isEmpty()) {
            throw notFound("ATTACHMENT_NOT_FOUND", "Attachment was not found");
        }
        AttachmentRow row = rows.getFirst();
        UUID taskId = row.taskId() == null ? findSubmissionTask(row.submissionId()).taskId() : row.taskId();
        requireTaskForMember(actorId, taskId);
        try {
            byte[] content = Files.readAllBytes(storage.resolve(row.storageKey()));
            return new AttachmentDownload(content, row.fileName(), row.contentType());
        } catch (IOException exception) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ATTACHMENT_READ_FAILED",
                    "Attachment could not be read");
        }
    }

    private AttachmentResponse storeAttachment(UUID actorId, UUID taskId, UUID submissionId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw badRequest("EMPTY_ATTACHMENT", "Attachment file must not be empty");
        }
        if (file.getSize() > 25L * 1024 * 1024) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "ATTACHMENT_TOO_LARGE", "Maximum file size is 25 MiB");
        }
        String originalName = file.getOriginalFilename() == null ? "attachment"
            : file.getOriginalFilename().replace('\\', '/');
        String fileName = originalName.substring(originalName.lastIndexOf('/') + 1);
        if (!StringUtils.hasText(fileName) || fileName.length() > 255 || fileName.contains("\r")
            || fileName.chars().anyMatch(Character::isISOControl)) {
            throw badRequest("INVALID_ATTACHMENT_NAME", "Attachment file name is invalid");
        }
        String contentType = clean(file.getContentType());
        if (contentType == null || contentType.length() > 255) {
            contentType = "application/octet-stream";
        }
        String storageKey;
        try {
            storageKey = storage.store(file.getBytes());
        } catch (IOException exception) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ATTACHMENT_STORE_FAILED",
                    "Attachment could not be stored");
        }
        UUID attachmentId = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO attachments (id, task_id, submission_id, file_name, content_type, file_size,
                                             storage_key, uploaded_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, attachmentId, taskId, submissionId, fileName, contentType, file.getSize(), storageKey,
                    actorId);
        } catch (RuntimeException exception) {
            try {
                storage.delete(storageKey);
            } catch (IOException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            throw exception;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        try {
                            storage.delete(storageKey);
                        } catch (IOException ignored) {
                            // Leave cleanup to operational storage maintenance if rollback cleanup fails.
                        }
                    }
                }
            });
        }
        return findAttachment(attachmentId);
    }

    private CommentResponse findComment(UUID commentId) {
        return jdbc.queryForObject("""
                SELECT id, task_id, user_id, content, created_at FROM task_comments WHERE id = ?
                """, (rs, row) -> new CommentResponse(rs.getObject("id", UUID.class),
                rs.getObject("task_id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getString("content"), rs.getTimestamp("created_at").toInstant()), commentId);
    }

    private List<CommentResponse> listComments(UUID taskId) {
        return jdbc.query("""
                SELECT id, task_id, user_id, content, created_at FROM task_comments WHERE task_id = ?
                ORDER BY created_at, id
                """, (rs, row) -> new CommentResponse(rs.getObject("id", UUID.class),
                rs.getObject("task_id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getString("content"), rs.getTimestamp("created_at").toInstant()), taskId);
    }

    private LabelResponse findLabel(UUID labelId) {
        List<LabelResponse> rows = jdbc.query("""
                SELECT id, project_id, name, color, created_at FROM labels WHERE id = ?
                """, TaskService::labelResponse, labelId);
        if (rows.isEmpty()) {
            throw notFound("LABEL_NOT_FOUND", "Label was not found");
        }
        return rows.getFirst();
    }

    private List<LabelResponse> listTaskLabels(UUID taskId) {
        return jdbc.query("""
                SELECT l.id, l.project_id, l.name, l.color, l.created_at
                FROM task_labels tl JOIN labels l ON l.id = tl.label_id
                WHERE tl.task_id = ? ORDER BY lower(l.name), l.id
                """, TaskService::labelResponse, taskId);
    }

    private List<AttachmentResponse> listTaskAttachments(UUID taskId) {
        return listAttachments("task_id", taskId);
    }

    private List<AttachmentResponse> listAttachments(String parentColumn, UUID parentId) {
        if (!"task_id".equals(parentColumn) && !"submission_id".equals(parentColumn)) {
            throw new IllegalArgumentException("Unsupported attachment parent column");
        }
        return jdbc.query("""
                SELECT id, task_id, submission_id, file_name, content_type, file_size, uploaded_by, uploaded_at
                FROM attachments""" + " WHERE " + parentColumn + " = ? ORDER BY uploaded_at, id", (rs, row) ->
                new AttachmentResponse(rs.getObject("id", UUID.class), rs.getObject("task_id", UUID.class),
                        rs.getObject("submission_id", UUID.class), rs.getString("file_name"),
                        rs.getString("content_type"), rs.getLong("file_size"),
                        rs.getObject("uploaded_by", UUID.class), rs.getTimestamp("uploaded_at").toInstant(),
                        "/api/v1/attachments/" + rs.getObject("id", UUID.class) + "/download"), parentId);
    }

    private AttachmentResponse findAttachment(UUID attachmentId) {
        List<AttachmentResponse> rows = jdbc.query("""
                SELECT id, task_id, submission_id, file_name, content_type, file_size, uploaded_by, uploaded_at
                FROM attachments WHERE id = ?
                """, (rs, row) -> new AttachmentResponse(rs.getObject("id", UUID.class),
                rs.getObject("task_id", UUID.class), rs.getObject("submission_id", UUID.class),
                rs.getString("file_name"), rs.getString("content_type"), rs.getLong("file_size"),
                rs.getObject("uploaded_by", UUID.class), rs.getTimestamp("uploaded_at").toInstant(),
                "/api/v1/attachments/" + attachmentId + "/download"), attachmentId);
        if (rows.isEmpty()) {
            throw notFound("ATTACHMENT_NOT_FOUND", "Attachment was not found");
        }
        return rows.getFirst();
    }

    private static LabelResponse labelResponse(ResultSet rs, int row) throws SQLException {
        return new LabelResponse(rs.getObject("id", UUID.class), rs.getObject("project_id", UUID.class),
                rs.getString("name"), rs.getString("color"), rs.getTimestamp("created_at").toInstant());
    }

    public record AttachmentDownload(byte[] content, String fileName, String contentType) {
    }

    private record AttachmentRow(UUID id, UUID taskId, UUID submissionId, String fileName, String contentType,
            long fileSize, UUID uploadedBy, java.time.Instant uploadedAt, String storageKey) {
    }

    private void awardStoryPoints(UUID submissionId, UUID taskId) {
        Integer storyPoints = jdbc.queryForObject("SELECT story_point FROM tasks WHERE id = ?",
                Integer.class, taskId);
        if (storyPoints == null) {
            return;
        }
        List<UUID> acceptedAssignees = jdbc.query("""
                SELECT assigned_to FROM task_assignments
                WHERE task_id = ? AND assignment_status = 'ACTIVE' AND acceptance_status = 'ACCEPTED'
                ORDER BY assigned_to
                """, (rs, row) -> rs.getObject(1, UUID.class), taskId);
        if (acceptedAssignees.isEmpty()) {
            return;
        }
        BigDecimal totalCents = BigDecimal.valueOf(storyPoints).movePointRight(2);
        BigDecimal[] split = totalCents.divideAndRemainder(BigDecimal.valueOf(acceptedAssignees.size()));
        for (int index = 0; index < acceptedAssignees.size(); index++) {
            BigDecimal cents = split[0].add(index < split[1].intValueExact() ? BigDecimal.ONE : BigDecimal.ZERO);
            BigDecimal each = cents.movePointLeft(2).setScale(2, RoundingMode.UNNECESSARY);
            UUID userId = acceptedAssignees.get(index);
            jdbc.update("""
                    INSERT INTO submission_contribution_awards (id, submission_id, user_id, awarded_story_points)
                    VALUES (?, ?, ?, ?)
                    """, UUID.randomUUID(), submissionId, userId, each);
        }
    }

    private List<SubmissionResponse> listSubmissions(UUID taskId) {
        List<SubmissionRow> rows = jdbc.query("""
                SELECT id, task_id, submitted_by, result_description, approval_status, reviewed_by,
                       review_comment, submitted_at, reviewed_at
                FROM task_submissions WHERE task_id = ? ORDER BY submitted_at DESC, id
                """, (rs, row) -> new SubmissionRow(rs.getObject("id", UUID.class),
                rs.getObject("task_id", UUID.class), rs.getObject("submitted_by", UUID.class),
                rs.getString("result_description"), rs.getString("approval_status"),
                rs.getObject("reviewed_by", UUID.class), rs.getString("review_comment"),
                rs.getTimestamp("submitted_at").toInstant(),
                rs.getTimestamp("reviewed_at") == null ? null : rs.getTimestamp("reviewed_at").toInstant()), taskId);
        return rows.stream().map(row -> submissionResponse(row, listAwards(row.id()))).toList();
    }

    private SubmissionResponse getSubmission(UUID submissionId) {
        List<SubmissionRow> rows = jdbc.query("""
                SELECT id, task_id, submitted_by, result_description, approval_status, reviewed_by,
                       review_comment, submitted_at, reviewed_at
                FROM task_submissions WHERE id = ?
                """, (rs, row) -> new SubmissionRow(rs.getObject("id", UUID.class),
                rs.getObject("task_id", UUID.class), rs.getObject("submitted_by", UUID.class),
                rs.getString("result_description"), rs.getString("approval_status"),
                rs.getObject("reviewed_by", UUID.class), rs.getString("review_comment"),
                rs.getTimestamp("submitted_at").toInstant(),
                rs.getTimestamp("reviewed_at") == null ? null : rs.getTimestamp("reviewed_at").toInstant()),
                submissionId);
        if (rows.isEmpty()) {
            throw notFound("SUBMISSION_NOT_FOUND", "Submission was not found");
        }
        SubmissionRow row = rows.getFirst();
        return submissionResponse(row, listAwards(row.id()));
    }

    private List<ContributionAwardResponse> listAwards(UUID submissionId) {
        return jdbc.query("""
                SELECT user_id, awarded_story_points, awarded_at
                FROM submission_contribution_awards WHERE submission_id = ? ORDER BY user_id
                """, (rs, row) -> new ContributionAwardResponse(rs.getObject("user_id", UUID.class),
                rs.getBigDecimal("awarded_story_points"), rs.getTimestamp("awarded_at").toInstant()), submissionId);
    }

    private SubmissionTask findSubmissionTask(UUID submissionId) {
        List<SubmissionTask> rows = jdbc.query("SELECT task_id FROM task_submissions WHERE id = ?",
                (rs, row) -> new SubmissionTask(rs.getObject("task_id", UUID.class)), submissionId);
        if (rows.isEmpty()) {
            throw notFound("SUBMISSION_NOT_FOUND", "Submission was not found");
        }
        return rows.getFirst();
    }

    private SubmissionState findSubmissionState(UUID submissionId, boolean lock) {
        String sql = "SELECT approval_status FROM task_submissions WHERE id = ?" + (lock ? " FOR UPDATE" : "");
        List<SubmissionState> rows = jdbc.query(sql,
                (rs, row) -> new SubmissionState(rs.getString("approval_status")), submissionId);
        if (rows.isEmpty()) {
            throw notFound("SUBMISSION_NOT_FOUND", "Submission was not found");
        }
        return rows.getFirst();
    }

    private SubmissionResponse submissionResponse(SubmissionRow row,
            List<ContributionAwardResponse> awards) {
        return new SubmissionResponse(row.id(), row.taskId(), row.submittedBy(), row.resultDescription(), row.status(),
            row.reviewedBy(), row.reviewComment(), row.submittedAt(), row.reviewedAt(), awards,
            listAttachments("submission_id", row.id()));
    }

    private TaskResponse requireTaskForActiveProjectMember(UUID actorId, UUID taskId) {
        users.requireActive(actorId);
        TaskRow row = findTask(taskId, false);
        projects.requireActiveProjectMember(actorId, row.projectId());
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

    private static Timestamp timestamp(java.time.Instant value) {
        return value == null ? null : Timestamp.from(value);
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

    private record SubmissionTask(UUID taskId) {
    }

    private record SubmissionState(String status) {
    }

    private record SubmissionRow(UUID id, UUID taskId, UUID submittedBy, String resultDescription, String status,
            UUID reviewedBy, String reviewComment, java.time.Instant submittedAt, java.time.Instant reviewedAt) {
    }
}