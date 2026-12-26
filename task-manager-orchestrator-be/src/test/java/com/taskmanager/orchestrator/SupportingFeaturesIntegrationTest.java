package com.taskmanager.orchestrator;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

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
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.taskmanager.orchestrator.notification.service.NotificationService;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("postgres-test")
class SupportingFeaturesIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired NotificationService notifications;

    @Test void dashboardAuditAndContributionReportsAreProjectScoped() throws Exception {
        String leader = registerAndLogin("reportleader", "reportleader@example.com");
        String projectId = createProject(leader, "Reports");
        createTask(leader, projectId, "Report task");

        mvc.perform(get("/api/v1/projects/{id}/dashboard", projectId).header("Authorization", bearer(leader)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.backlog").value(1))
                .andExpect(jsonPath("$.inProgress").value(0)).andExpect(jsonPath("$.recentActivity").isArray());
        mvc.perform(get("/api/v1/projects/{id}/contributions", projectId).header("Authorization", bearer(leader)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].username").value("reportleader"))
                .andExpect(jsonPath("$[0].storyPoints").value(0));
        mvc.perform(get("/api/v1/projects/{id}/audit-events", projectId).header("Authorization", bearer(leader))
                        .param("eventType", "TASK_CREATED").param("page", "0").param("size", "10"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].eventType").value("TASK_CREATED"));
    }

    @Test void notificationsArePrivateIdempotentlyReadableAndRemindersAreDeduplicated() throws Exception {
        String leader = registerAndLogin("notifyleader", "notifyleader@example.com");
        String member = registerAndLogin("notifymember", "notifymember@example.com");
        String projectId = createProject(leader, "Notifications");
        String taskId = createTask(leader, projectId, "Reminder target");
        UUID leaderId = userId(leader);
        UUID memberId = userId(member);
        UUID projectUuid = UUID.fromString(projectId);
        UUID taskUuid = UUID.fromString(taskId);
        UUID noticeId = UUID.randomUUID();
        jdbc.update("insert into notifications(id,user_id,project_id,task_id,type,title,content) values (?,?,?,?,'TEST','Private notice','Only for leader')",
                noticeId, leaderId, projectUuid, taskUuid);
        mvc.perform(get("/api/v1/notifications").header("Authorization", bearer(member)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(patch("/api/v1/notifications/{id}/read", noticeId).header("Authorization", bearer(member)))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/api/v1/notifications/{id}/read", noticeId).header("Authorization", bearer(leader)))
                .andExpect(status().isNoContent());
        mvc.perform(patch("/api/v1/notifications/{id}/read", noticeId).header("Authorization", bearer(leader)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/notifications").header("Authorization", bearer(leader)).param("unreadOnly", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));

        jdbc.update("insert into task_assignments(task_id,assigned_by,assigned_to,acceptance_status,accepted_at) values (?,?,?,'ACCEPTED',now())",
                taskUuid, leaderId, memberId);
        jdbc.update("update tasks set deadline=now()+interval '24 hours 30 seconds' where id=?", taskUuid);
        notifications.processDeadlineReminders();
        notifications.processDeadlineReminders();
        org.junit.jupiter.api.Assertions.assertEquals(1, jdbc.queryForObject(
                "select count(*) from task_deadline_reminders where task_id=? and user_id=?", Integer.class,
                taskUuid, memberId));
        org.junit.jupiter.api.Assertions.assertEquals(1, jdbc.queryForObject(
                "select count(*) from notifications where deduplication_key like ?", Integer.class,
                "deadline:" + taskUuid + ":" + memberId + ":%"));
    }

    @Test void attachmentDownloadRequiresProjectMembership() throws Exception {
        String leader = registerAndLogin("fileleader", "fileleader@example.com");
        String member = registerAndLogin("filemember", "filemember@example.com");
        String outsider = registerAndLogin("fileoutsider", "fileoutsider@example.com");
        String projectId = createProject(leader, "Files");
        addMember(leader, projectId, "filemember@example.com");
        String taskId = createTask(leader, projectId, "File task");
        MockMultipartFile file = new MockMultipartFile("file", "../reference.txt", "text/plain",
                "local attachment".getBytes(StandardCharsets.UTF_8));
        MvcResult upload = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/v1/tasks/{id}/attachments", taskId).file(file)
                        .header("Authorization", bearer(member)))
                .andExpect(status().isCreated()).andReturn();
        String attachmentId = JsonPath.read(upload.getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/api/v1/attachments/{id}/download", attachmentId).header("Authorization", bearer(outsider)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/attachments/{id}/download", attachmentId).header("Authorization", bearer(member)))
                .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().bytes("local attachment".getBytes(StandardCharsets.UTF_8)));
    }

    private String createTask(String token, String projectId, String title) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/projects/{id}/tasks", projectId)
                        .header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\",\"storyPoint\":3}"))
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private String createProject(String token, String name) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/projects").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"projectName\":\"" + name + "\"}"))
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
                                + "\",\"fullname\":\"Feature User\",\"password\":\"secure-password-123\"}"))
                .andExpect(status().isCreated());
        MvcResult result = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + username + "\",\"password\":\"secure-password-123\"}"))
                .andExpect(status().isOk()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private UUID userId(String token) throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/users/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andReturn();
        return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.id"));
    }

    private static String bearer(String token) { return "Bearer " + token; }
}
