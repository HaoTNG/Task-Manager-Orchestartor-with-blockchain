package com.taskmanager.orchestrator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("postgres-test")
class MvpEndpointCoverageIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    void userProfileAndStatelessLogoutEndpointsWork() throws Exception {
        String suffix = suffix();
        String token = registerAndLogin("profile" + suffix, "profile" + suffix + "@example.com");
        mvc.perform(patch("/api/v1/users/me").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullname\":\"Updated Name\",\"phoneNumber\":\"+123456789\",\"address\":\"New address\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fullname").value("Updated Name"))
                .andExpect(jsonPath("$.phoneNumber").value("+123456789"))
                .andExpect(jsonPath("$.address").value("New address"));
        mvc.perform(post("/api/v1/auth/logout").header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        // JWT logout is intentionally stateless; clients discard the token.
        mvc.perform(get("/api/v1/users/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.username").value("profile" + suffix));
    }

    @Test
    void projectCrudMembershipInvitationDeclineRevokeAndArchiveEndpointsWork() throws Exception {
        String suffix = suffix();
        String leader = registerAndLogin("leader" + suffix, "leader" + suffix + "@example.com");
        String member = registerAndLogin("member" + suffix, "member" + suffix + "@example.com");
        String accepted = registerAndLogin("accept" + suffix, "accept" + suffix + "@example.com");
        String declined = registerAndLogin("decline" + suffix, "decline" + suffix + "@example.com");
        String projectId = createProject(leader, "Endpoint coverage " + suffix);

        mvc.perform(get("/api/v1/projects").header("Authorization", bearer(leader)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == '" + projectId + "')]").isNotEmpty());
        mvc.perform(patch("/api/v1/projects/{id}", projectId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectName\":\"Updated project\",\"description\":\"updated\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.projectName").value("Updated project"));
        mvc.perform(post("/api/v1/projects/{id}/members", projectId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"member" + suffix + "@example.com\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.role").value("MEMBER"));
        mvc.perform(get("/api/v1/projects/{id}/members", projectId).header("Authorization", bearer(leader)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.email == 'member" + suffix + "@example.com')]").isNotEmpty());
        mvc.perform(patch("/api/v1/projects/{projectId}/members/{userId}/role", projectId, userId(member))
                        .header("Authorization", bearer(leader)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"LEADER\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(patch("/api/v1/projects/{projectId}/members/{userId}/role", projectId, userId(member))
                        .header("Authorization", bearer(leader)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"MEMBER\"}"))
                .andExpect(status().isNoContent());

        Invitation invite = invite(leader, projectId, "accept" + suffix + "@example.com");
        mvc.perform(post("/api/v1/projects/{id}/invitations/accept", projectId).header("Authorization", bearer(accepted))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + invite.token() + "\"}"))
                .andExpect(status().isNoContent());
        Invitation declineInvite = invite(leader, projectId, "decline" + suffix + "@example.com");
        mvc.perform(post("/api/v1/projects/{id}/invitations/decline", projectId).header("Authorization", bearer(declined))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + declineInvite.token() + "\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/projects/{id}/invitations/accept", projectId).header("Authorization", bearer(declined))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + declineInvite.token() + "\"}"))
                .andExpect(status().isConflict());

        Invitation revoked = invite(leader, projectId, "member" + suffix + "@example.com");
        mvc.perform(delete("/api/v1/projects/{projectId}/invitations/{invitationId}", projectId, revoked.id())
                        .header("Authorization", bearer(leader)))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/projects/{id}/invitations/accept", projectId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + revoked.token() + "\"}"))
                .andExpect(status().isConflict());

        mvc.perform(post("/api/v1/projects/{id}/archive", projectId).header("Authorization", bearer(leader)))
                .andExpect(status().isNoContent());
        mvc.perform(patch("/api/v1/projects/{id}", projectId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectName\":\"Forbidden after archive\"}"))
                .andExpect(status().isConflict());
        assertNotEquals("", projectId);
    }

    @Test
    void taskAssignmentAttachmentsLabelsCommentsReviewAndDeleteEndpointsWork() throws Exception {
        String suffix = suffix();
        String leader = registerAndLogin("taskowner" + suffix, "taskowner" + suffix + "@example.com");
        String member = registerAndLogin("worker" + suffix, "worker" + suffix + "@example.com");
        String projectId = createProject(leader, "Task endpoints " + suffix);
        mvc.perform(post("/api/v1/projects/{id}/members", projectId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"worker" + suffix + "@example.com\"}"))
                .andExpect(status().isCreated());

        MvcResult taskResult = mvc.perform(post("/api/v1/projects/{id}/tasks", projectId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Full flow\",\"description\":\"Initial\",\"priority\":\"HIGH\",\"storyPoint\":5}"))
                .andExpect(status().isCreated()).andReturn();
        String taskId = JsonPath.read(taskResult.getResponse().getContentAsString(), "$.id");
        mvc.perform(patch("/api/v1/tasks/{id}", taskId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Updated flow\",\"description\":\"Updated\",\"priority\":\"URGENT\",\"storyPoint\":3}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Updated flow"));
        MvcResult labelResult = mvc.perform(post("/api/v1/projects/{id}/labels", projectId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"qa-" + suffix + "\",\"color\":\"#336699\"}"))
                .andExpect(status().isCreated()).andReturn();
        String labelId = JsonPath.read(labelResult.getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/api/v1/projects/{id}/labels", projectId).header("Authorization", bearer(member)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("qa-" + suffix));
        mvc.perform(post("/api/v1/tasks/{taskId}/labels/{labelId}", taskId, labelId).header("Authorization", bearer(member)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/projects/{id}/tasks", projectId).header("Authorization", bearer(leader))
                        .param("status", "BACKLOG").param("priority", "URGENT").param("labelId", labelId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        MockMultipartFile taskFile = new MockMultipartFile("file", "../reference.txt", "text/plain", "task file".getBytes(StandardCharsets.UTF_8));
        MvcResult taskUpload = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/v1/tasks/{id}/attachments", taskId).file(taskFile).header("Authorization", bearer(member)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.fileName").value("reference.txt")).andReturn();
        String taskAttachmentId = JsonPath.read(taskUpload.getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/api/v1/attachments/{id}/download", taskAttachmentId).header("Authorization", bearer(leader)))
                .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .bytes("task file".getBytes(StandardCharsets.UTF_8)));

        mvc.perform(post("/api/v1/tasks/{id}/assignments", taskId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"assigneeIds\":[\"" + userId(member) + "\"]}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/tasks/{id}/accept", taskId).header("Authorization", bearer(member)))
                .andExpect(status().isNoContent());
        mvc.perform(patch("/api/v1/tasks/{id}/status", taskId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"TODO\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/projects/{id}/tasks", projectId).header("Authorization", bearer(leader))
                        .param("status", "TODO").param("priority", "URGENT")
                        .param("assigneeId", userId(member)).param("labelId", labelId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(delete("/api/v1/tasks/{taskId}/labels/{labelId}", taskId, labelId).header("Authorization", bearer(member)))
                .andExpect(status().isNoContent());
        mvc.perform(patch("/api/v1/tasks/{id}/status", taskId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/v1/tasks/{id}/status", taskId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_REVIEW\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/tasks/{id}/comments", taskId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Ready for review\"}"))
                .andExpect(status().isCreated());
        MvcResult submission = mvc.perform(post("/api/v1/tasks/{id}/submissions", taskId).header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"resultDescription\":\"Delivered\"}"))
                .andExpect(status().isCreated()).andReturn();
        String submissionId = JsonPath.read(submission.getResponse().getContentAsString(), "$.id");
        MockMultipartFile submissionFile = new MockMultipartFile("file", "deliverable.txt", "text/plain", "submission file".getBytes(StandardCharsets.UTF_8));
        MvcResult submissionUpload = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/v1/submissions/{id}/attachments", submissionId).file(submissionFile).header("Authorization", bearer(member)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.submissionId").value(submissionId)).andReturn();
        String submissionAttachmentId = JsonPath.read(submissionUpload.getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/api/v1/attachments/{id}/download", submissionAttachmentId).header("Authorization", bearer(member)))
                .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .bytes("submission file".getBytes(StandardCharsets.UTF_8)));
        mvc.perform(post("/api/v1/submissions/{id}/review", submissionId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"approved\":true,\"comment\":\"Accepted\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.approvalStatus").value("APPROVED"));
        mvc.perform(get("/api/v1/tasks/{id}", taskId).header("Authorization", bearer(member)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.task.status").value("DONE"))
                .andExpect(jsonPath("$.attachments.length()").value(1)).andExpect(jsonPath("$.submissions.length()").value(1));

        MvcResult deleteTask = mvc.perform(post("/api/v1/projects/{id}/tasks", projectId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Delete me\"}"))
                .andExpect(status().isCreated()).andReturn();
        String deleteTaskId = JsonPath.read(deleteTask.getResponse().getContentAsString(), "$.id");
        mvc.perform(delete("/api/v1/tasks/{id}", deleteTaskId).header("Authorization", bearer(leader)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/tasks/{id}", deleteTaskId).header("Authorization", bearer(leader)))
                .andExpect(status().isNotFound());
    }

    @Test
    void notificationReadAllAndClaimRaceEndpointsWork() throws Exception {
        String suffix = suffix();
        String leader = registerAndLogin("raceleader" + suffix, "raceleader" + suffix + "@example.com");
        String memberA = registerAndLogin("racea" + suffix, "racea" + suffix + "@example.com");
        String memberB = registerAndLogin("raceb" + suffix, "raceb" + suffix + "@example.com");
        String projectId = createProject(leader, "Concurrency " + suffix);
        for (String email : new String[] { "racea" + suffix + "@example.com", "raceb" + suffix + "@example.com" }) {
            mvc.perform(post("/api/v1/projects/{id}/members", projectId).header("Authorization", bearer(leader))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\"}"))
                    .andExpect(status().isCreated());
        }
        MvcResult taskResult = mvc.perform(post("/api/v1/projects/{id}/tasks", projectId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Race task\"}"))
                .andExpect(status().isCreated()).andReturn();
        String taskId = JsonPath.read(taskResult.getResponse().getContentAsString(), "$.id");

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = pool.submit(() -> claimStatus(memberA, taskId, ready, start));
            Future<Integer> second = pool.submit(() -> claimStatus(memberB, taskId, ready, start));
            ready.await();
            start.countDown();
            int firstStatus = first.get();
            int secondStatus = second.get();
            assertTrue((firstStatus == 200 && secondStatus == 409) || (firstStatus == 409 && secondStatus == 200),
                    "Exactly one concurrent claim must succeed; received " + firstStatus + " and " + secondStatus);
        } finally {
            pool.shutdownNow();
        }

        UUID leaderId = UUID.fromString(userId(leader));
        UUID projectUuid = UUID.fromString(projectId);
        UUID taskUuid = UUID.fromString(taskId);
        jdbc.update("insert into notifications(user_id,project_id,task_id,type,title,content) values (?,?,?,'TEST','Unread one','content'),(?,?,?,'TEST','Unread two','content')",
                leaderId, projectUuid, taskUuid, leaderId, projectUuid, taskUuid);
        mvc.perform(get("/api/v1/notifications").header("Authorization", bearer(leader)).param("unreadOnly", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(post("/api/v1/notifications/read-all").header("Authorization", bearer(leader)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.updated").value(2));
        mvc.perform(get("/api/v1/notifications").header("Authorization", bearer(leader)).param("unreadOnly", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        assertEquals(0, jdbc.queryForObject("select count(*) from notifications where user_id=? and is_read=false", Integer.class, leaderId));
    }

    private int claimStatus(String token, String taskId, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        start.await();
        return mvc.perform(post("/api/v1/tasks/{id}/claim", taskId).header("Authorization", bearer(token)))
                .andReturn().getResponse().getStatus();
    }

    private String createProject(String token, String name) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/projects").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"projectName\":\"" + name + "\"}"))
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private Invitation invite(String leader, String projectId, String email) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/projects/{id}/invitations", projectId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\",\"role\":\"MEMBER\"}"))
                .andExpect(status().isCreated()).andReturn();
        return new Invitation(JsonPath.read(result.getResponse().getContentAsString(), "$.id"),
                JsonPath.read(result.getResponse().getContentAsString(), "$.token"));
    }

    private String registerAndLogin(String username, String email) throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"email\":\"" + email
                                + "\",\"fullname\":\"Coverage User\",\"password\":\"secure-password-123\"}"))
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

    private static String bearer(String token) { return "Bearer " + token; }
    private static String suffix() { return UUID.randomUUID().toString().substring(0, 8); }
    private record Invitation(String id, String token) { }
}
