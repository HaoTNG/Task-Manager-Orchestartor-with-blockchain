package com.taskorchestrator.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void createProjectTablesForH2() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS projects (
                        id UUID PRIMARY KEY,
                        project_name VARCHAR(160) NOT NULL,
                        description CLOB,
                        status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
                        created_by UUID NOT NULL REFERENCES users(id),
                        created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        archived_at TIMESTAMP WITH TIME ZONE,
                        CHECK (status IN ('ACTIVE', 'ARCHIVED')),
                        CHECK ((status = 'ACTIVE' AND archived_at IS NULL) OR (status = 'ARCHIVED' AND archived_at IS NOT NULL))
                )
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS memberships (
                        user_id UUID NOT NULL REFERENCES users(id),
                        project_id UUID NOT NULL REFERENCES projects(id),
                        project_role VARCHAR(16) NOT NULL,
                        membership_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
                        joined_at TIMESTAMP WITH TIME ZONE,
                        created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        PRIMARY KEY (user_id, project_id),
                        CHECK (project_role IN ('LEADER', 'MEMBER')),
                        CHECK (membership_status IN ('INVITED', 'ACTIVE', 'DECLINED', 'REMOVED'))
                )
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS project_invitations (
                        id UUID PRIMARY KEY,
                        project_id UUID NOT NULL REFERENCES projects(id),
                        invited_email VARCHAR(254) NOT NULL,
                        invited_role VARCHAR(16) NOT NULL,
                        token_hash VARCHAR(128) NOT NULL UNIQUE,
                        status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
                        invited_by UUID NOT NULL REFERENCES users(id),
                        accepted_by UUID REFERENCES users(id),
                        created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
                        responded_at TIMESTAMP WITH TIME ZONE,
                        revoked_at TIMESTAMP WITH TIME ZONE,
                        CHECK (invited_role IN ('LEADER', 'MEMBER')),
                        CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'REVOKED', 'EXPIRED'))
                )
                """);
                jdbc.execute("""
                                CREATE TABLE IF NOT EXISTS audit_events (
                                        id UUID PRIMARY KEY, project_id UUID NOT NULL REFERENCES projects(id), task_id UUID,
                                        actor_id UUID NOT NULL REFERENCES users(id), event_type VARCHAR(80) NOT NULL,
                                        description CLOB, metadata CLOB NOT NULL,
                                        occurred_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                                )
                                """);
    }

    @Test
    void creatorBecomesLeaderAndProjectIsListedOnlyForActiveMembers() throws Exception {
        UserSession owner = registerAndLogin();
        Project project = createProject(owner.token());

        mvc.perform(get("/api/v1/projects").header("Authorization", bearer(owner.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(project.id().toString()))
                .andExpect(jsonPath("$[0].currentUserRole").value("LEADER"));
        mvc.perform(get("/api/v1/projects/{id}/members", project.id())
                        .header("Authorization", bearer(owner.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].userId").value(owner.userId().toString()))
                .andExpect(jsonPath("$[0].role").value("LEADER"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM memberships WHERE project_id = ?", Integer.class,
                project.id())).isEqualTo(1);
    }

    @Test
    void nonMemberCannotReadProjectAndMemberCannotManageIt() throws Exception {
        UserSession owner = registerAndLogin();
        UserSession stranger = registerAndLogin();
        Project project = createProject(owner.token());
        UserSession member = registerAndLogin();
        addMember(owner.token(), project.id(), member.email());

        mvc.perform(get("/api/v1/projects/{id}", project.id())
                        .header("Authorization", bearer(stranger.token())))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/api/v1/projects/{id}", project.id())
                        .header("Authorization", bearer(member.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectName\":\"Not allowed\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PROJECT_LEADER_REQUIRED"));
    }

    @Test
    void leaderCannotDemoteTheLastLeaderButCanPromoteMember() throws Exception {
        UserSession owner = registerAndLogin();
        UserSession member = registerAndLogin();
        Project project = createProject(owner.token());
        addMember(owner.token(), project.id(), member.email());

        mvc.perform(patch("/api/v1/projects/{projectId}/members/{userId}/role", project.id(), owner.userId())
                        .header("Authorization", bearer(owner.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"MEMBER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_LEADER"));

        mvc.perform(patch("/api/v1/projects/{projectId}/members/{userId}/role", project.id(), member.userId())
                        .header("Authorization", bearer(owner.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"LEADER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("LEADER"));
    }

    @Test
    void invitationStoresOnlyHashAndCanBeRedeemedOnceByMatchingEmail() throws Exception {
        UserSession owner = registerAndLogin();
        UserSession invitee = registerAndLogin();
        Project project = createProject(owner.token());
        JsonNode invitation = createInvitation(owner.token(), project.id(), invitee.email());
        String token = invitation.get("token").asText();
        String storedHash = jdbc.queryForObject("SELECT token_hash FROM project_invitations WHERE id = ?",
                String.class, UUID.fromString(invitation.get("id").asText()));
        assertThat(storedHash).isNotEqualTo(token);
        assertThat(storedHash).hasSize(43);

        mvc.perform(post("/api/v1/projects/{id}/invitations/accept", project.id())
                        .header("Authorization", bearer(invitee.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":%s}".formatted(quote(token))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/projects/{id}/members", project.id())
                        .header("Authorization", bearer(owner.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[1].email").value(invitee.email()));
        mvc.perform(post("/api/v1/projects/{id}/invitations/accept", project.id())
                        .header("Authorization", bearer(invitee.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":%s}".formatted(quote(token))))
                .andExpect(status().isNotFound());
    }

    @Test
    void invitationRequiresEmailMatchAndCanBeRevoked() throws Exception {
        UserSession owner = registerAndLogin();
        UserSession intended = registerAndLogin();
        UserSession wrongUser = registerAndLogin();
        Project project = createProject(owner.token());
        JsonNode invitation = createInvitation(owner.token(), project.id(), intended.email());
        String token = invitation.get("token").asText();

        mvc.perform(post("/api/v1/projects/{id}/invitations/accept", project.id())
                        .header("Authorization", bearer(wrongUser.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":%s}".formatted(quote(token))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVITATION_EMAIL_MISMATCH"));
        mvc.perform(delete("/api/v1/projects/{projectId}/invitations/{invitationId}", project.id(),
                        invitation.get("id").asText())
                        .header("Authorization", bearer(owner.token())))
                .andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT status FROM project_invitations WHERE id = ?", String.class,
                UUID.fromString(invitation.get("id").asText()))).isEqualTo("REVOKED");
        mvc.perform(post("/api/v1/projects/{id}/invitations/accept", project.id())
                        .header("Authorization", bearer(intended.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":%s}".formatted(quote(token))))
                .andExpect(status().isNotFound());
    }

    @Test
    void projectCanBeArchivedButCannotBeMutatedAfterward() throws Exception {
        UserSession owner = registerAndLogin();
        Project project = createProject(owner.token());

        mvc.perform(post("/api/v1/projects/{id}/archive", project.id())
                        .header("Authorization", bearer(owner.token())))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/projects/{id}", project.id())
                        .header("Authorization", bearer(owner.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
        mvc.perform(patch("/api/v1/projects/{id}", project.id())
                        .header("Authorization", bearer(owner.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectName\":\"No longer editable\"}"))
                .andExpect(status().isNotFound());
    }

    private UserSession registerAndLogin() throws Exception {
        String id = UUID.randomUUID().toString();
        String username = "member-" + id.substring(0, 8);
        String email = "member-" + id + "@example.test";
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"%s","email":"%s","fullname":"Project Tester","password":"Correct-Horse-42"}
                                """.formatted(username, email)))
                .andExpect(status().isCreated());
        MvcResult login = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identifier":"%s","password":"Correct-Horse-42"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(login.getResponse().getContentAsString()).get("accessToken").asText();
        UUID userId = UUID.fromString(objectMapper.readTree(login.getResponse().getContentAsString())
                .get("user").get("id").asText());
        return new UserSession(username, email, token, userId);
    }

    private Project createProject(String token) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/projects")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectName\":\"MVP project\",\"description\":\"Project test\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return new Project(UUID.fromString(json.get("id").asText()));
    }

    private void addMember(String token, UUID projectId, String email) throws Exception {
        mvc.perform(post("/api/v1/projects/{id}/members", projectId)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":%s,\"role\":\"MEMBER\"}".formatted(quote(email))))
                .andExpect(status().isCreated());
    }

    private JsonNode createInvitation(String token, UUID projectId, String email) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/projects/{id}/invitations", projectId)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":%s,\"role\":\"MEMBER\"}".formatted(quote(email))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private record UserSession(String username, String email, String token, UUID userId) {
    }

    private record Project(UUID id) {
    }
}
