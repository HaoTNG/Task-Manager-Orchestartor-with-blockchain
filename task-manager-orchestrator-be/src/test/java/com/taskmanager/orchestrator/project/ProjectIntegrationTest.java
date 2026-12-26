package com.taskmanager.orchestrator.project;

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
class ProjectIntegrationTest {
    @Autowired MockMvc mvc;
        @Autowired JdbcTemplate jdbc;

    @Test void projectCreationIsLeaderScopedAndInvitationCanOnlyBeUsedOnce() throws Exception {
        String leader = registerAndLogin("leader", "leader@example.com");
        String member = registerAndLogin("member", "member@example.com");
        String outsider = registerAndLogin("outsider", "outsider@example.com");
        String projectId = createProject(leader, "MVP project");

        mvc.perform(get("/api/v1/projects/{id}", projectId).header("Authorization", bearer(outsider)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/projects/{id}", projectId).header("Authorization", bearer(leader)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.projectName").value("MVP project"));

        MvcResult invitation = mvc.perform(post("/api/v1/projects/{id}/invitations", projectId)
                        .header("Authorization", bearer(leader)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"member@example.com\",\"role\":\"MEMBER\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.token").isNotEmpty()).andReturn();
        String token = JsonPath.read(invitation.getResponse().getContentAsString(), "$.token");
        String invitationId = JsonPath.read(invitation.getResponse().getContentAsString(), "$.id");
        String storedHash = jdbc.queryForObject("select token_hash from project_invitations where id=?",
                String.class, java.util.UUID.fromString(invitationId));
        org.junit.jupiter.api.Assertions.assertNotEquals(token, storedHash);
        org.junit.jupiter.api.Assertions.assertTrue(storedHash.matches("[0-9a-f]{64}"));

        mvc.perform(post("/api/v1/projects/{id}/invitations/accept", projectId)
                        .header("Authorization", bearer(outsider)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/projects/{id}/invitations/accept", projectId)
                        .header("Authorization", bearer(member)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/projects/{id}/invitations/accept", projectId)
                        .header("Authorization", bearer(member)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/v1/projects/{id}/members", projectId).header("Authorization", bearer(member)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.email == 'member@example.com')]").isNotEmpty());
        mvc.perform(post("/api/v1/projects/{id}/invitations", projectId)
                        .header("Authorization", bearer(leader)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"other@example.com\",\"role\":\"MEMBER\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test void projectMustRetainAtLeastOneLeaderAndMembersCannotArchive() throws Exception {
        String leader = registerAndLogin("owner", "owner@example.com");
        String member = registerAndLogin("collaborator", "collaborator@example.com");
        String projectId = createProject(leader, "Roles");
        mvc.perform(post("/api/v1/projects/{id}/members", projectId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"owner@example.com\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.role").value("LEADER"));
        mvc.perform(post("/api/v1/projects/{id}/members", projectId).header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"collaborator@example.com\"}"))
                .andExpect(status().isCreated());
        mvc.perform(patch("/api/v1/projects/{id}/members/{userId}/role", projectId, userId(leader))
                        .header("Authorization", bearer(leader)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"MEMBER\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/projects/{id}/archive", projectId).header("Authorization", bearer(member)))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/v1/projects/{id}/members/{userId}/role", projectId, userId(member))
                        .header("Authorization", bearer(leader)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"LEADER\"}"))
                .andExpect(status().isNoContent());
    }

    private String createProject(String token, String name) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/projects").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectName\":\"" + name + "\",\"description\":\"integration\"}"))
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private String registerAndLogin(String username, String email) throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"email\":\"" + email
                                + "\",\"fullname\":\"Test User\",\"password\":\"secure-password-123\"}"))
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
}
