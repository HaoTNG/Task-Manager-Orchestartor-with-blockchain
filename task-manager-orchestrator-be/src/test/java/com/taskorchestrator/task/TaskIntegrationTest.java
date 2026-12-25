package com.taskorchestrator.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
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
