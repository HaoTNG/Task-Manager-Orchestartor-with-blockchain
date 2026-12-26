package com.taskmanager.orchestrator.task;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("postgres-test")
class TaskIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test void claimIsSingleWinnerAndOnlyAcceptedAssigneeCanProgressTask() throws Exception {
        String leader = registerAndLogin("taskleader", "taskleader@example.com");
        String member = registerAndLogin("taskmember", "taskmember@example.com");
        String projectId = createProject(leader);
        addMember(leader, projectId, "taskmember@example.com");
        String taskId = createTask(leader, projectId, "{\"title\":\"Claimable\",\"storyPoint\":5}");

        mvc.perform(patch("/api/v1/tasks/{id}/status", taskId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_REVIEW\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/tasks/{id}/claim", taskId).header("Authorization", bearer(member)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("TODO"));
        mvc.perform(post("/api/v1/tasks/{id}/claim", taskId).header("Authorization", bearer(leader)))
                .andExpect(status().isConflict());
        mvc.perform(patch("/api/v1/tasks/{id}/status", taskId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        mvc.perform(patch("/api/v1/tasks/{id}/status", taskId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_REVIEW\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_REVIEW"));
        mvc.perform(post("/api/v1/tasks/{id}/comments", taskId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Progress note\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.taskId").value(taskId))
                .andExpect(jsonPath("$.userId").isNotEmpty());
        MvcResult label = mvc.perform(post("/api/v1/projects/{id}/labels", projectId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"backend\",\"color\":\"#336699\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.projectId").value(projectId)).andReturn();
        String labelId = JsonPath.read(label.getResponse().getContentAsString(), "$.id");
        mvc.perform(post("/api/v1/tasks/{taskId}/labels/{labelId}", taskId, labelId)
                        .header("Authorization", bearer(member)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/tasks/{id}", taskId).header("Authorization", bearer(member)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.comments[0].userId").isNotEmpty())
                .andExpect(jsonPath("$.labels[0].name").value("backend"));
        mvc.perform(post("/api/v1/tasks/{id}/submissions", taskId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"resultDescription\":\"First result\"}"))
                .andExpect(status().isCreated());
    }

    @Test void onlyLeaderCreatesRootAndReviewRejectThenApproveAwardsPointsOnce() throws Exception {
        String leader = registerAndLogin("reviewleader", "reviewleader@example.com");
        String member = registerAndLogin("reviewmember", "reviewmember@example.com");
        String teammate = registerAndLogin("reviewteammate", "reviewteammate@example.com");
        String projectId = createProject(leader);
        addMember(leader, projectId, "reviewmember@example.com");
        addMember(leader, projectId, "reviewteammate@example.com");
        mvc.perform(post("/api/v1/projects/{id}/tasks", projectId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Not allowed\"}"))
                .andExpect(status().isForbidden());
        String parentId = createTask(leader, projectId, "{\"title\":\"Root\",\"storyPoint\":3}");
        String subtaskId = createTask(member, projectId, "{\"title\":\"Subtask\",\"parentTaskId\":\"" + parentId + "\"}");
        mvc.perform(get("/api/v1/tasks/{id}", subtaskId).header("Authorization", bearer(leader)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.task.parentTaskId").value(parentId));

        mvc.perform(post("/api/v1/tasks/{id}/claim", parentId).header("Authorization", bearer(member)))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/tasks/{id}/assignments", parentId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeIds\":[\"" + userId(teammate) + "\"]}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/tasks/{id}/accept", parentId).header("Authorization", bearer(teammate)))
                .andExpect(status().isNoContent());
        setStatus(member, parentId, "IN_PROGRESS");
        setStatus(member, parentId, "IN_REVIEW");
        MvcResult rejected = mvc.perform(post("/api/v1/tasks/{id}/submissions", parentId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"resultDescription\":\"Needs revision\"}"))
                .andExpect(status().isCreated()).andReturn();
        String rejectedId = JsonPath.read(rejected.getResponse().getContentAsString(), "$.id");
        mvc.perform(post("/api/v1/submissions/{id}/review", rejectedId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"approved\":false}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/submissions/{id}/review", rejectedId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"approved\":false,\"comment\":\"Please revise\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.approvalStatus").value("REJECTED"));
        mvc.perform(get("/api/v1/tasks/{id}", parentId).header("Authorization", bearer(leader)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.task.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.submissions.length()").value(1));

        setStatus(member, parentId, "IN_REVIEW");
        MvcResult approved = mvc.perform(post("/api/v1/tasks/{id}/submissions", parentId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"resultDescription\":\"Final result\"}"))
                .andExpect(status().isCreated()).andReturn();
        String approvedId = JsonPath.read(approved.getResponse().getContentAsString(), "$.id");
        mvc.perform(post("/api/v1/submissions/{id}/review", approvedId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"approved\":true,\"comment\":\"Accepted\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.approvalStatus").value("APPROVED"));
        mvc.perform(post("/api/v1/submissions/{id}/review", approvedId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"approved\":true}"))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/v1/tasks/{id}", parentId).header("Authorization", bearer(leader)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.task.status").value("DONE"));
        org.junit.jupiter.api.Assertions.assertEquals(2, jdbc.queryForObject(
                "select count(*) from submission_contribution_awards where submission_id=?", Integer.class,
                java.util.UUID.fromString(approvedId)));
        org.junit.jupiter.api.Assertions.assertEquals(1.50, jdbc.queryForObject(
                "select awarded_story_points from submission_contribution_awards where submission_id=? and user_id=?",
                java.math.BigDecimal.class, java.util.UUID.fromString(approvedId), userIdAsUuid(member)).doubleValue());
        org.junit.jupiter.api.Assertions.assertEquals(1.50, jdbc.queryForObject(
                "select awarded_story_points from submission_contribution_awards where submission_id=? and user_id=?",
                java.math.BigDecimal.class, java.util.UUID.fromString(approvedId), userIdAsUuid(teammate)).doubleValue());
    }

    private void setStatus(String token, String taskId, String statusValue) throws Exception {
        mvc.perform(patch("/api/v1/tasks/{id}/status", taskId).header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + statusValue + "\"}"))
                .andExpect(status().isOk());
    }

    private String createTask(String token, String projectId, String request) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/projects/{id}/tasks", projectId)
                        .header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private String createProject(String token) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/projects").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"projectName\":\"Task project\"}"))
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private void addMember(String leader, String projectId, String email) throws Exception {
        mvc.perform(post("/api/v1/projects/{id}/members", projectId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isCreated());
    }

    private String registerAndLogin(String username, String email) throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"email\":\"" + email
                                + "\",\"fullname\":\"Task User\",\"password\":\"secure-password-123\"}"))
                .andExpect(status().isCreated());
        MvcResult result = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + username + "\",\"password\":\"secure-password-123\"}"))
                .andExpect(status().isOk()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

        private String userId(String token) throws Exception {
                MvcResult result = mvc.perform(get("/api/v1/users/me").header("Authorization", bearer(token)))
                                .andExpect(status().isOk()).andReturn();
                return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        }

        private java.util.UUID userIdAsUuid(String token) throws Exception {
                return java.util.UUID.fromString(userId(token));
        }

    private static String bearer(String token) { return "Bearer " + token; }
}
