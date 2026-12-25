package com.taskorchestrator.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.taskorchestrator.notification.NotificationService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TaskIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbc;

        @Autowired
        NotificationService notifications;

    @BeforeEach
    void createTaskTablesForH2() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS projects (
                    id UUID PRIMARY KEY, project_name VARCHAR(160) NOT NULL, description CLOB,
                    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE', created_by UUID NOT NULL REFERENCES users(id),
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    archived_at TIMESTAMP WITH TIME ZONE
                )
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS memberships (
                    user_id UUID NOT NULL REFERENCES users(id), project_id UUID NOT NULL REFERENCES projects(id),
                    project_role VARCHAR(16) NOT NULL, membership_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
                    joined_at TIMESTAMP WITH TIME ZONE,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (user_id, project_id)
                )
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS tasks (
                    id UUID PRIMARY KEY, project_id UUID NOT NULL REFERENCES projects(id),
                    parent_task_id UUID REFERENCES tasks(id), title VARCHAR(200) NOT NULL, description CLOB,
                    priority VARCHAR(16) NOT NULL DEFAULT 'MEDIUM', status VARCHAR(20) NOT NULL DEFAULT 'BACKLOG',
                    deadline TIMESTAMP WITH TIME ZONE, story_point INTEGER, created_by UUID NOT NULL REFERENCES users(id),
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    completed_at TIMESTAMP WITH TIME ZONE, deleted_at TIMESTAMP WITH TIME ZONE,
                    version BIGINT NOT NULL DEFAULT 0,
                    CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
                    CHECK (status IN ('BACKLOG', 'TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE')),
                    CHECK (story_point IS NULL OR story_point IN (1, 2, 3, 5, 8, 13, 21)),
                    CHECK (parent_task_id IS NULL OR parent_task_id <> id),
                    CHECK ((status = 'DONE' AND completed_at IS NOT NULL)
                        OR (status <> 'DONE' AND completed_at IS NULL))
                )
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS task_assignments (
                    id UUID PRIMARY KEY, task_id UUID NOT NULL REFERENCES tasks(id),
                    assigned_by UUID REFERENCES users(id), assigned_to UUID NOT NULL REFERENCES users(id),
                    acceptance_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
                    assignment_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
                    assigned_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    accepted_at TIMESTAMP WITH TIME ZONE, removed_at TIMESTAMP WITH TIME ZONE,
                    CHECK (acceptance_status IN ('PENDING', 'ACCEPTED')),
                    CHECK (assignment_status IN ('ACTIVE', 'REMOVED')),
                    CHECK ((acceptance_status = 'PENDING' AND accepted_at IS NULL)
                        OR (acceptance_status = 'ACCEPTED' AND accepted_at IS NOT NULL)),
                    CHECK ((assignment_status = 'ACTIVE' AND removed_at IS NULL)
                        OR (assignment_status = 'REMOVED' AND removed_at IS NOT NULL))
                )
                """);
                jdbc.execute("""
                                CREATE TABLE IF NOT EXISTS task_submissions (
                                        id UUID PRIMARY KEY, task_id UUID NOT NULL REFERENCES tasks(id),
                                        submitted_by UUID NOT NULL REFERENCES users(id), result_description CLOB,
                                        approval_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
                                        reviewed_by UUID REFERENCES users(id), review_comment CLOB,
                                        submitted_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                        reviewed_at TIMESTAMP WITH TIME ZONE,
                                        CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED')),
                                        CHECK ((approval_status = 'PENDING' AND reviewed_by IS NULL AND reviewed_at IS NULL)
                                                OR (approval_status IN ('APPROVED', 'REJECTED')
                                                        AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)),
                                        CHECK (approval_status <> 'REJECTED' OR
                                                (review_comment IS NOT NULL AND length(trim(review_comment)) > 0))
                                )
                                """);
                jdbc.execute("""
                                CREATE TABLE IF NOT EXISTS submission_contribution_awards (
                                        id UUID PRIMARY KEY, submission_id UUID NOT NULL REFERENCES task_submissions(id),
                                        user_id UUID NOT NULL REFERENCES users(id), awarded_story_points NUMERIC(7, 2) NOT NULL,
                                        awarded_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                        UNIQUE (submission_id, user_id), CHECK (awarded_story_points >= 0)
                                )
                                """);
                jdbc.execute("""
                                CREATE TABLE IF NOT EXISTS task_comments (
                                        id UUID PRIMARY KEY, task_id UUID NOT NULL REFERENCES tasks(id),
                                        user_id UUID NOT NULL REFERENCES users(id), content CLOB NOT NULL,
                                        created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                                )
                                """);
                jdbc.execute("""
                                CREATE TABLE IF NOT EXISTS labels (
                                        id UUID PRIMARY KEY, project_id UUID NOT NULL REFERENCES projects(id),
                                        name VARCHAR(60) NOT NULL, color VARCHAR(16),
                                            created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                            UNIQUE (project_id, name)
                                )
                                """);
                jdbc.execute("""
                                CREATE TABLE IF NOT EXISTS task_labels (
                                        task_id UUID NOT NULL REFERENCES tasks(id), label_id UUID NOT NULL REFERENCES labels(id),
                                        created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                        PRIMARY KEY (task_id, label_id)
                                )
                                """);
                jdbc.execute("""
                                CREATE TABLE IF NOT EXISTS attachments (
                                        id UUID PRIMARY KEY, task_id UUID REFERENCES tasks(id),
                                        submission_id UUID REFERENCES task_submissions(id), file_name VARCHAR(255) NOT NULL,
                                            content_type VARCHAR(255) NOT NULL, file_size BIGINT NOT NULL, storage_key VARCHAR(512) NOT NULL UNIQUE,
                                        uploaded_by UUID NOT NULL REFERENCES users(id),
                                        uploaded_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                        CHECK ((task_id IS NOT NULL) <> (submission_id IS NOT NULL)),
                                        CHECK (file_size > 0 AND file_size <= 26214400)
                                )
                                """);
                jdbc.execute("""
                                CREATE TABLE IF NOT EXISTS audit_events (
                                        id UUID PRIMARY KEY, project_id UUID NOT NULL REFERENCES projects(id),
                                        task_id UUID REFERENCES tasks(id), actor_id UUID NOT NULL REFERENCES users(id),
                                        event_type VARCHAR(80) NOT NULL, description CLOB, metadata CLOB NOT NULL,
                                        occurred_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                                )
                                """);
                jdbc.execute("""
                                CREATE TABLE IF NOT EXISTS notifications (
                                        id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id),
                                        project_id UUID REFERENCES projects(id), task_id UUID REFERENCES tasks(id),
                                        type VARCHAR(80) NOT NULL, title VARCHAR(200) NOT NULL, content CLOB,
                                        is_read BOOLEAN NOT NULL DEFAULT FALSE, deduplication_key VARCHAR(200) UNIQUE,
                                        created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                        read_at TIMESTAMP WITH TIME ZONE,
                                        CHECK ((is_read AND read_at IS NOT NULL) OR (NOT is_read AND read_at IS NULL))
                                )
                                """);
                jdbc.execute("""
                                CREATE TABLE IF NOT EXISTS task_deadline_reminders (
                                        id UUID PRIMARY KEY, task_id UUID NOT NULL REFERENCES tasks(id),
                                        user_id UUID NOT NULL REFERENCES users(id),
                                        deadline_at TIMESTAMP WITH TIME ZONE NOT NULL,
                                        reminder_at TIMESTAMP WITH TIME ZONE NOT NULL,
                                        sent_at TIMESTAMP WITH TIME ZONE,
                                        created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                        UNIQUE (task_id, user_id, deadline_at)
                                )
                                """);
    }

    @Test
    void leaderCreatesRootMemberCreatesSubtaskAndProjectScopedReadIsEnforced() throws Exception {
        UserSession leader = registerAndLogin();
        UserSession member = registerAndLogin();
        UserSession stranger = registerAndLogin();
        UUID projectId = createProject(leader.token());
        addMember(leader.token(), projectId, member.email());
        JsonNode root = createTask(leader.token(), projectId, "Root", null, 5);

        mvc.perform(post("/api/v1/projects/{projectId}/tasks", projectId)
                        .header("Authorization", bearer(member.token()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Root denied\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PROJECT_LEADER_REQUIRED"));
        JsonNode child = createTask(member.token(), projectId, "Child", root.get("id").asText(), null);
        mvc.perform(get("/api/v1/tasks/{taskId}", root.get("id").asText())
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtasks[0].id").value(child.get("id").asText()));
        mvc.perform(get("/api/v1/tasks/{taskId}", root.get("id").asText())
                        .header("Authorization", bearer(stranger.token())))
                .andExpect(status().isNotFound());
        MvcResult listed = mvc.perform(get("/api/v1/projects/{projectId}/tasks", projectId)
                        .param("status", "BACKLOG").param("priority", "MEDIUM")
                        .header("Authorization", bearer(leader.token())))
                .andExpect(status().isOk()).andReturn();
        assertThat(objectMapper.readTree(listed.getResponse().getContentAsString())).hasSize(2);
    }

    @Test
    void assignmentMustBeAcceptedBeforeMemberMovesTaskThroughWorkflow() throws Exception {
        UserSession leader = registerAndLogin();
        UserSession member = registerAndLogin();
        UUID projectId = createProject(leader.token());
        addMember(leader.token(), projectId, member.email());
        JsonNode task = createTask(leader.token(), projectId, "Assigned", null, 3);
        UUID taskId = UUID.fromString(task.get("id").asText());

        mvc.perform(post("/api/v1/tasks/{taskId}/assignments", taskId)
                        .header("Authorization", bearer(leader.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userIds\":[\"%s\"]}".formatted(member.userId())))
                .andExpect(status().isOk());
        updateStatus(member.token(), taskId, "IN_PROGRESS").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCEPTED_ASSIGNMENT_REQUIRED"));
        mvc.perform(post("/api/v1/tasks/{taskId}/accept", taskId)
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("TODO"));
        updateStatus(member.token(), taskId, "IN_PROGRESS").andExpect(status().isOk());
        updateStatus(member.token(), taskId, "IN_REVIEW").andExpect(status().isOk());
        updateStatus(member.token(), taskId, "DONE").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TASK_TRANSITION"));
        mvc.perform(get("/api/v1/tasks/{taskId}", taskId).header("Authorization", bearer(leader.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignments[0].acceptanceStatus").value("ACCEPTED"));
    }

    @Test
    void backlogClaimCanOnlySucceedOnceAndCanBeFilteredByAssignee() throws Exception {
        UserSession leader = registerAndLogin();
        UserSession firstMember = registerAndLogin();
        UserSession secondMember = registerAndLogin();
        UUID projectId = createProject(leader.token());
        addMember(leader.token(), projectId, firstMember.email());
        addMember(leader.token(), projectId, secondMember.email());
        UUID taskId = UUID.fromString(createTask(leader.token(), projectId, "Claim me", null, null)
                .get("id").asText());

        mvc.perform(post("/api/v1/tasks/{taskId}/claim", taskId)
                        .header("Authorization", bearer(firstMember.token())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("TODO"));
        mvc.perform(post("/api/v1/tasks/{taskId}/claim", taskId)
                        .header("Authorization", bearer(secondMember.token())))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TASK_NOT_CLAIMABLE"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM task_assignments WHERE task_id = ?", Integer.class,
                taskId)).isEqualTo(1);
        mvc.perform(get("/api/v1/projects/{projectId}/tasks", projectId)
                        .param("assigneeId", firstMember.userId().toString()).param("status", "TODO")
                        .header("Authorization", bearer(leader.token())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(taskId.toString()));
    }

    @Test
    void storyPointsAreValidatedAndTaskCanBeUpdated() throws Exception {
        UserSession leader = registerAndLogin();
        UUID projectId = createProject(leader.token());
        mvc.perform(post("/api/v1/projects/{projectId}/tasks", projectId)
                        .header("Authorization", bearer(leader.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Bad points\",\"storyPoint\":4}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_STORY_POINT"));
        JsonNode task = createTask(leader.token(), projectId, "Before update", null, 1);
        mvc.perform(patch("/api/v1/tasks/{taskId}", task.get("id").asText())
                        .header("Authorization", bearer(leader.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Updated\",\"priority\":\"HIGH\",\"clearStoryPoint\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Updated"))
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.storyPoint").doesNotExist());
    }

    @Test
    void submissionRejectionPreservesHistoryAndApprovalAwardsPointsOnce() throws Exception {
        UserSession leader = registerAndLogin();
        UserSession member = registerAndLogin();
        UserSession coAssignee = registerAndLogin();
        UUID projectId = createProject(leader.token());
        addMember(leader.token(), projectId, member.email());
        addMember(leader.token(), projectId, coAssignee.email());
        JsonNode task = createTask(leader.token(), projectId, "Reviewable", null, 5);
        UUID taskId = UUID.fromString(task.get("id").asText());
        assign(leader.token(), taskId, member.userId(), coAssignee.userId());
        acceptAssignment(member.token(), taskId);
        acceptAssignment(coAssignee.token(), taskId);
        updateStatus(member.token(), taskId, "IN_PROGRESS").andExpect(status().isOk());
        updateStatus(member.token(), taskId, "IN_REVIEW").andExpect(status().isOk());

        JsonNode firstSubmission = submit(member.token(), taskId, "First attempt");
        MockMultipartFile submissionFile = new MockMultipartFile("file", "results.txt", "text/plain",
                "results".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        mvc.perform(multipart("/api/v1/submissions/{submissionId}/attachments", firstSubmission.get("id").asText())
                        .file(submissionFile).header("Authorization", bearer(member.token())))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.submissionId").value(firstSubmission.get("id").asText()));
        mvc.perform(multipart("/api/v1/submissions/{submissionId}/attachments", firstSubmission.get("id").asText())
                        .file(submissionFile).header("Authorization", bearer(coAssignee.token())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUBMISSION_OWNER_REQUIRED"));
        mvc.perform(post("/api/v1/submissions/{submissionId}/review", firstSubmission.get("id").asText())
                        .header("Authorization", bearer(leader.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REJECTION_REASON_REQUIRED"));
        mvc.perform(post("/api/v1/submissions/{submissionId}/review", firstSubmission.get("id").asText())
                        .header("Authorization", bearer(leader.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":false,\"reviewComment\":\"Please include test results\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("REJECTED"));
        assertThat(jdbc.queryForObject("SELECT status FROM tasks WHERE id = ?", String.class, taskId))
                .isEqualTo("IN_PROGRESS");

        updateStatus(member.token(), taskId, "IN_REVIEW").andExpect(status().isOk());
        JsonNode secondSubmission = submit(member.token(), taskId, "Second attempt");
        mvc.perform(post("/api/v1/submissions/{submissionId}/review", secondSubmission.get("id").asText())
                        .header("Authorization", bearer(leader.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true,\"reviewComment\":\"Verified\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("APPROVED"))
                .andExpect(jsonPath("$.contributionAwards.length()").value(2));
        assertThat(jdbc.queryForObject("SELECT status FROM tasks WHERE id = ?", String.class, taskId))
                .isEqualTo("DONE");
        assertThat(jdbc.queryForObject("""
                SELECT sum(awarded_story_points) FROM submission_contribution_awards WHERE submission_id = ?
                """, java.math.BigDecimal.class, UUID.fromString(secondSubmission.get("id").asText())))
                .isEqualByComparingTo("5.00");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM task_submissions WHERE task_id = ?", Integer.class,
                taskId)).isEqualTo(2);
        mvc.perform(get("/api/v1/tasks/{taskId}", taskId).header("Authorization", bearer(member.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissions.length()").value(2))
                .andExpect(jsonPath("$.submissions[0].approvalStatus").value("APPROVED"));
        mvc.perform(post("/api/v1/submissions/{submissionId}/review", secondSubmission.get("id").asText())
                        .header("Authorization", bearer(leader.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBMISSION_ALREADY_REVIEWED"));
    }

    @Test
    void onlyAcceptedAssigneesCanSubmitAndOnlyLeadersCanReview() throws Exception {
        UserSession leader = registerAndLogin();
        UserSession member = registerAndLogin();
        UserSession stranger = registerAndLogin();
        UUID projectId = createProject(leader.token());
        addMember(leader.token(), projectId, member.email());
        UUID taskId = UUID.fromString(createTask(leader.token(), projectId, "Access", null, null)
                .get("id").asText());
        assign(leader.token(), taskId, member.userId());
        updateStatus(leader.token(), taskId, "IN_PROGRESS").andExpect(status().isConflict());
        acceptAssignment(member.token(), taskId);
        updateStatus(member.token(), taskId, "IN_PROGRESS").andExpect(status().isOk());
        updateStatus(member.token(), taskId, "IN_REVIEW").andExpect(status().isOk());
        JsonNode submission = submit(member.token(), taskId, "Member work");

        mvc.perform(post("/api/v1/submissions/{submissionId}/review", submission.get("id").asText())
                        .header("Authorization", bearer(member.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/tasks/{taskId}/submissions", taskId)
                        .header("Authorization", bearer(stranger.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resultDescription\":\"No access\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/tasks/{taskId}/submissions", taskId)
                        .header("Authorization", bearer(member.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resultDescription\":\"Duplicate pending\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBMISSION_PENDING"));
    }

    @Test
    void commentsLabelsAttachmentsAndProjectAuditAreScopedAndQueryable() throws Exception {
        UserSession leader = registerAndLogin();
        UserSession member = registerAndLogin();
        UserSession stranger = registerAndLogin();
        UUID projectId = createProject(leader.token());
        addMember(leader.token(), projectId, member.email());
        UUID taskId = UUID.fromString(createTask(leader.token(), projectId, "Supporting features", null, null)
                .get("id").asText());

        MvcResult createdLabel = mvc.perform(post("/api/v1/projects/{projectId}/labels", projectId)
                        .header("Authorization", bearer(member.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Backend\",\"color\":\"#336699\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("Backend"))
                .andReturn();
        UUID labelId = UUID.fromString(objectMapper.readTree(createdLabel.getResponse().getContentAsString())
                .get("id").asText());
        mvc.perform(post("/api/v1/projects/{projectId}/labels", projectId)
                        .header("Authorization", bearer(member.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Backend\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LABEL_EXISTS"));
        mvc.perform(post("/api/v1/tasks/{taskId}/labels/{labelId}", taskId, labelId)
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/tasks/{taskId}/labels/{labelId}", taskId, labelId)
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LABEL_ALREADY_ATTACHED"));
        mvc.perform(get("/api/v1/projects/{projectId}/tasks", projectId).param("labelId", labelId.toString())
                        .header("Authorization", bearer(leader.token())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(taskId.toString()));

        mvc.perform(post("/api/v1/tasks/{taskId}/comments", taskId)
                        .header("Authorization", bearer(member.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"  Looks good  \"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.content").value("Looks good"));

        byte[] bytes = "private attachment bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        MockMultipartFile upload = new MockMultipartFile("file", "../../notes.txt", "text/plain", bytes);
        MvcResult uploaded = mvc.perform(multipart("/api/v1/tasks/{taskId}/attachments", taskId).file(upload)
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.fileName").value("notes.txt"))
                .andReturn();
        UUID attachmentId = UUID.fromString(objectMapper.readTree(uploaded.getResponse().getContentAsString())
                .get("id").asText());
        mvc.perform(get("/api/v1/attachments/{attachmentId}/download", attachmentId)
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isOk()).andExpect(result -> assertThat(result.getResponse().getContentAsByteArray())
                        .isEqualTo(bytes));
        mvc.perform(get("/api/v1/attachments/{attachmentId}/download", attachmentId)
                        .header("Authorization", bearer(stranger.token())))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/tasks/{taskId}/labels/{labelId}", taskId, labelId)
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/tasks/{taskId}", taskId).header("Authorization", bearer(leader.token())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.comments.length()").value(1))
                .andExpect(jsonPath("$.labels.length()").value(0))
                .andExpect(jsonPath("$.attachments.length()").value(1));
        mvc.perform(get("/api/v1/projects/{projectId}/audit-events", projectId)
                        .param("actorId", member.userId().toString()).param("eventType", "TASK_COMMENTED")
                        .param("page", "0").param("size", "5")
                        .header("Authorization", bearer(leader.token())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].actorId").value(member.userId().toString()))
                .andExpect(jsonPath("$.content[0].metadata").isMap());
        mvc.perform(get("/api/v1/projects/{projectId}/audit-events", projectId)
                        .header("Authorization", bearer(stranger.token())))
                .andExpect(status().isNotFound());
    }

    @Test
    void dashboardAndContributionReportsAggregateProjectDataAndEnforceMembership() throws Exception {
        UserSession leader = registerAndLogin();
        UserSession member = registerAndLogin();
        UserSession stranger = registerAndLogin();
        UUID projectId = createProject(leader.token());
        addMember(leader.token(), projectId, member.email());

        UUID completedTaskId = UUID.fromString(createTask(leader.token(), projectId, "Completed report task", null, 5)
                .get("id").asText());
        assign(leader.token(), completedTaskId, member.userId());
        acceptAssignment(member.token(), completedTaskId);
        updateStatus(member.token(), completedTaskId, "IN_PROGRESS").andExpect(status().isOk());
        updateStatus(member.token(), completedTaskId, "IN_REVIEW").andExpect(status().isOk());
        JsonNode submission = submit(member.token(), completedTaskId, "Ready for reporting");
        mvc.perform(post("/api/v1/submissions/{submissionId}/review", submission.get("id").asText())
                        .header("Authorization", bearer(leader.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true}"))
                .andExpect(status().isOk());

        UUID dueTodayId = UUID.fromString(createTask(leader.token(), projectId, "Due today", null, null)
                .get("id").asText());
        UUID overdueId = UUID.fromString(createTask(leader.token(), projectId, "Overdue", null, null)
                .get("id").asText());
        Instant todayEnd = LocalDate.now(ZoneOffset.UTC).plusDays(1).atStartOfDay(ZoneOffset.UTC)
                .toInstant().minusSeconds(1);
        jdbc.update("UPDATE tasks SET deadline = ? WHERE id = ?", todayEnd, dueTodayId);
        jdbc.update("UPDATE tasks SET deadline = ? WHERE id = ?", todayEnd.minusSeconds(2 * 24 * 60 * 60), overdueId);

        mvc.perform(get("/api/v1/projects/{projectId}/dashboard", projectId)
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTasks").value(3))
                .andExpect(jsonPath("$.openTasks").value(2))
                .andExpect(jsonPath("$.overdueTasks").value(1))
                .andExpect(jsonPath("$.tasksByStatus.DONE").value(1))
                .andExpect(jsonPath("$.tasksByStatus.BACKLOG").value(2))
                .andExpect(jsonPath("$.todayTasks.length()").value(1))
                .andExpect(jsonPath("$.todayTasks[0].id").value(dueTodayId.toString()))
                .andExpect(jsonPath("$.recentActivity.length()").isNumber());

        mvc.perform(get("/api/v1/projects/{projectId}/contributions", projectId)
                        .header("Authorization", bearer(leader.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAwardedStoryPoints").value(5.0))
                .andExpect(jsonPath("$.members[?(@.userId=='" + member.userId() + "')].awardedStoryPoints")
                        .value(org.hamcrest.Matchers.contains(5.0)))
                .andExpect(jsonPath("$.members[?(@.userId=='" + member.userId() + "')].completedTasks")
                        .value(org.hamcrest.Matchers.contains(1)));

        mvc.perform(get("/api/v1/projects/{projectId}/dashboard", projectId)
                        .header("Authorization", bearer(stranger.token())))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/projects/{projectId}/contributions", projectId)
                        .header("Authorization", bearer(stranger.token())))
                .andExpect(status().isNotFound());
    }

    @Test
    void notificationsArePrivateReadableAndGeneratedForAssignmentAndReview() throws Exception {
        UserSession leader = registerAndLogin();
        UserSession member = registerAndLogin();
        UserSession stranger = registerAndLogin();
        UUID projectId = createProject(leader.token());
        addMember(leader.token(), projectId, member.email());
        UUID taskId = UUID.fromString(createTask(leader.token(), projectId, "Notification task", null, null)
                .get("id").asText());
        assign(leader.token(), taskId, member.userId());

        MvcResult assignmentResult = mvc.perform(get("/api/v1/notifications")
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].type").value("TASK_ASSIGNED"))
                .andExpect(jsonPath("$.content[0].read").value(false))
                .andReturn();
        UUID notificationId = UUID.fromString(objectMapper.readTree(assignmentResult.getResponse().getContentAsString())
                .get("content").get(0).get("id").asText());
        mvc.perform(patch("/api/v1/notifications/{notificationId}/read", notificationId)
                        .header("Authorization", bearer(stranger.token())))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/api/v1/notifications/{notificationId}/read", notificationId)
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.read").value(true))
                .andExpect(jsonPath("$.readAt").exists());
        mvc.perform(get("/api/v1/notifications").param("unreadOnly", "true")
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));

        acceptAssignment(member.token(), taskId);
        updateStatus(member.token(), taskId, "IN_PROGRESS").andExpect(status().isOk());
        updateStatus(member.token(), taskId, "IN_REVIEW").andExpect(status().isOk());
        JsonNode submission = submit(member.token(), taskId, "Submitted for review");
        mvc.perform(post("/api/v1/submissions/{submissionId}/review", submission.get("id").asText())
                        .header("Authorization", bearer(leader.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":false,\"reviewComment\":\"Please add details\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/notifications").param("unreadOnly", "true")
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].type").value("SUBMISSION_REJECTED"))
                .andExpect(jsonPath("$.content[0].content").value(org.hamcrest.Matchers.containsString("Please add details")));
        mvc.perform(post("/api/v1/notifications/read-all")
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/notifications").param("unreadOnly", "true")
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        updateStatus(member.token(), taskId, "IN_REVIEW").andExpect(status().isOk());
        JsonNode approvedSubmission = submit(member.token(), taskId, "Resubmitted successfully");
        mvc.perform(post("/api/v1/submissions/{submissionId}/review", approvedSubmission.get("id").asText())
                        .header("Authorization", bearer(leader.token())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/notifications").param("unreadOnly", "true")
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].type").value("SUBMISSION_APPROVED"));
        mvc.perform(get("/api/v1/notifications")
                        .header("Authorization", bearer(stranger.token())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void deadlineReminderIsCreatedOnceForEachActiveAssignee() throws Exception {
        UserSession leader = registerAndLogin();
        UserSession member = registerAndLogin();
        UUID projectId = createProject(leader.token());
        addMember(leader.token(), projectId, member.email());
        UUID taskId = UUID.fromString(createTask(leader.token(), projectId, "Upcoming deadline", null, null)
                .get("id").asText());
        assign(leader.token(), taskId, member.userId());
        Instant deadline = Instant.now().plusSeconds(23 * 60 * 60);
        jdbc.update("UPDATE tasks SET deadline = ? WHERE id = ?", deadline, taskId);

        notifications.processDeadlineReminders();
        notifications.processDeadlineReminders();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM task_deadline_reminders WHERE task_id = ?", Integer.class,
                taskId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM task_deadline_reminders "
                + "WHERE task_id = ? AND sent_at IS NOT NULL", Integer.class, taskId)).isEqualTo(1);
        mvc.perform(get("/api/v1/notifications").param("unreadOnly", "true")
                        .header("Authorization", bearer(member.token())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications "
                + "WHERE user_id = ? AND type = 'DEADLINE_REMINDER'", Integer.class, member.userId())).isEqualTo(1);
    }

    private UserSession registerAndLogin() throws Exception {
        String id = UUID.randomUUID().toString();
        String email = "task-user-" + id + "@example.test";
        String username = "task-user-" + id.substring(0, 8);
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"email\":\"%s\",\"fullname\":\"Task Tester\","
                                .formatted(username, email) + "\"password\":\"Correct-Horse-42\"}"))
                .andExpect(status().isCreated());
        MvcResult result = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"%s\",\"password\":\"Correct-Horse-42\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return new UserSession(email, json.get("accessToken").asText(),
                UUID.fromString(json.get("user").get("id").asText()));
    }

    private UUID createProject(String token) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/projects").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"projectName\":\"Task test project\"}"))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private void addMember(String token, UUID projectId, String email) throws Exception {
        mvc.perform(post("/api/v1/projects/{projectId}/members", projectId).header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"role\":\"MEMBER\"}".formatted(email)))
                .andExpect(status().isCreated());
    }

    private JsonNode createTask(String token, UUID projectId, String title, String parentId, Integer storyPoint)
            throws Exception {
        String parent = parentId == null ? "" : "\"parentTaskId\":\"" + parentId + "\",";
        String points = storyPoint == null ? "" : "\"storyPoint\":" + storyPoint + ",";
        MvcResult result = mvc.perform(post("/api/v1/projects/{projectId}/tasks", projectId)
                        .header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                        .content("{" + parent + points + "\"title\":\"" + title + "\"}"))
                .andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

        private void assign(String token, UUID taskId, UUID... userIds) throws Exception {
                String ids = java.util.Arrays.stream(userIds).map(id -> "\"" + id + "\"")
                                .collect(java.util.stream.Collectors.joining(","));
                mvc.perform(post("/api/v1/tasks/{taskId}/assignments", taskId)
                                                .header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                                                .content("{\"userIds\":[" + ids + "]}"))
                                .andExpect(status().isOk());
        }

        private void acceptAssignment(String token, UUID taskId) throws Exception {
                mvc.perform(post("/api/v1/tasks/{taskId}/accept", taskId).header("Authorization", bearer(token)))
                                .andExpect(status().isOk());
        }

        private JsonNode submit(String token, UUID taskId, String description) throws Exception {
                MvcResult result = mvc.perform(post("/api/v1/tasks/{taskId}/submissions", taskId)
                                                .header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                                                .content("{\"resultDescription\":\"" + description + "\"}"))
                                .andExpect(status().isCreated()).andReturn();
                return objectMapper.readTree(result.getResponse().getContentAsString());
        }

    private ResultActions updateStatus(String token, UUID taskId, String taskStatus) throws Exception {
        return mvc.perform(patch("/api/v1/tasks/{taskId}/status", taskId)
                .header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + taskStatus + "\"}"));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private record UserSession(String email, String token, UUID userId) {
    }
}
