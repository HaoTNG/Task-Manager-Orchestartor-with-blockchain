package com.taskmanager.orchestrator.project.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskmanager.orchestrator.common.exception.ApiException;
import com.taskmanager.orchestrator.project.dto.request.InvitationRequest;
import com.taskmanager.orchestrator.project.dto.request.ProjectRequest;
import com.taskmanager.orchestrator.project.dto.response.InvitationResponse;
import com.taskmanager.orchestrator.project.dto.response.ProjectResponse;
import com.taskmanager.orchestrator.project.repository.ProjectRepository;

@Service
public class ProjectService {
    private final ProjectRepository projects;
    private final JdbcTemplate jdbc;
    private final SecureRandom random = new SecureRandom();
    public ProjectService(ProjectRepository projects, JdbcTemplate jdbc) { this.projects = projects; this.jdbc = jdbc; }

    @Transactional
    public ProjectResponse create(UUID actor, ProjectRequest request) {
        ProjectResponse project = projects.create(actor, request.projectName().trim(), clean(request.description()));
        jdbc.update("insert into memberships(user_id,project_id,project_role,membership_status,joined_at) values (?,?,'LEADER','ACTIVE',now())", actor, project.id());
        audit(project.id(), actor, "PROJECT_CREATED", "Project created");
        return project;
    }
    @Transactional(readOnly = true)
    public List<ProjectResponse> list(UUID actor) { return projects.listFor(actor); }
    @Transactional(readOnly = true)
    public ProjectResponse get(UUID actor, UUID id) { requireMember(actor,id); return project(id); }
    @Transactional
    public ProjectResponse update(UUID actor, UUID id, ProjectRequest request) {
        requireLeader(actor,id); projects.update(id, request.projectName().trim(), clean(request.description())); audit(id,actor,"PROJECT_UPDATED","Project updated"); return project(id);
    }
    @Transactional
    public void archive(UUID actor, UUID id) { requireLeader(actor,id); projects.archive(id); audit(id,actor,"PROJECT_ARCHIVED","Project archived"); }

    @Transactional(readOnly = true)
    public List<Member> members(UUID actor, UUID projectId) {
        requireMember(actor,projectId);
        return jdbc.query("select u.id,u.username,u.email,u.fullname,m.project_role,m.joined_at from memberships m join users u on u.id=m.user_id where m.project_id=? and m.membership_status='ACTIVE' order by m.joined_at",
                (rs,n) -> new Member(rs.getObject("id",UUID.class),rs.getString("username"),rs.getString("email"),rs.getString("fullname"),rs.getString("project_role"),rs.getTimestamp("joined_at").toInstant()), projectId);
    }
    @Transactional
    public Member addMember(UUID actor, UUID projectId, String email) {
        requireLeader(actor,projectId);
        lockProject(projectId);
        requireLeader(actor,projectId);
        var found = jdbc.query("select id,username,email,fullname from users where lower(email)=lower(?) and is_active", (rs,n) -> new Object[]{rs.getObject("id",UUID.class),rs.getString("username"),rs.getString("email"),rs.getString("fullname")}, email.trim()).stream().findFirst().orElseThrow(() -> ApiException.notFound("Active user not found"));
        UUID userId=(UUID)found[0];
        jdbc.update("insert into memberships(user_id,project_id,project_role,membership_status,joined_at) values (?,?,'MEMBER','ACTIVE',now()) on conflict(user_id,project_id) do update set project_role=case when memberships.membership_status='ACTIVE' then memberships.project_role else 'MEMBER' end,membership_status='ACTIVE',joined_at=coalesce(memberships.joined_at,now()),updated_at=now()", userId,projectId);
        audit(projectId,actor,"MEMBER_ADDED","Project member added");
        return members(actor,projectId).stream().filter(m -> m.id().equals(userId)).findFirst().orElseThrow();
    }
    @Transactional
    public void changeRole(UUID actor, UUID projectId, UUID userId, String role) {
        requireLeader(actor,projectId);
        lockProject(projectId);
        requireLeader(actor,projectId);
        if (!List.of("LEADER","MEMBER").contains(role)) throw new ApiException(HttpStatus.BAD_REQUEST,"Invalid role");
        if ("MEMBER".equals(role) && "LEADER".equals(projects.role(userId,projectId).orElse(null))) {
            Integer count=jdbc.queryForObject("select count(*) from memberships where project_id=? and membership_status='ACTIVE' and project_role='LEADER'",Integer.class,projectId);
            if (count != null && count <= 1) throw ApiException.conflict("Project must keep at least one leader");
        }
        if (jdbc.update("update memberships set project_role=?,updated_at=now() where project_id=? and user_id=? and membership_status='ACTIVE'",role,projectId,userId)==0) throw ApiException.notFound("Active member not found");
        audit(projectId,actor,"MEMBER_ROLE_CHANGED","Project member role changed");
    }

    @Transactional
    public InvitationResponse invite(UUID actor, UUID projectId, InvitationRequest request) {
        requireLeader(actor,projectId);
        String email=request.email().trim().toLowerCase(Locale.ROOT);
        String token=randomToken(); String hash=sha256(token); Instant expiry=Instant.now().plus(7,ChronoUnit.DAYS);
        jdbc.update("update project_invitations set status='EXPIRED' where project_id=? and lower(invited_email)=? and status='PENDING' and expires_at<=now()",projectId,email);
        try {
            var row=jdbc.queryForMap("insert into project_invitations(project_id,invited_email,invited_role,token_hash,invited_by,expires_at) values (?,?,?,?,?,?) returning id,created_at",projectId,email,request.role(),hash,actor,java.sql.Timestamp.from(expiry));
            audit(projectId,actor,"INVITATION_CREATED","Project invitation created");
            return new InvitationResponse((UUID)row.get("id"),email,request.role(),"PENDING",expiry,token);
        } catch (org.springframework.dao.DataIntegrityViolationException exception) { throw ApiException.conflict("A pending invitation already exists for this email"); }
    }
    @Transactional
    public void respondToInvitation(UUID actor, UUID projectId, String token, boolean accept) {
        var invitation=jdbc.query("select id,invited_email,invited_role,expires_at,status from project_invitations where project_id=? and token_hash=? for update",(rs,n)->new Invite(rs.getObject("id",UUID.class),rs.getString("invited_email"),rs.getString("invited_role"),rs.getTimestamp("expires_at").toInstant(),rs.getString("status")),projectId,sha256(token)).stream().findFirst().orElseThrow(()->ApiException.notFound("Invitation not found"));
        String email=jdbc.queryForObject("select email from users where id=? and is_active",String.class,actor);
        if (!email.equalsIgnoreCase(invitation.email())) throw ApiException.forbidden("Invitation email does not match the signed-in account");
        if (!"PENDING".equals(invitation.status()) || !invitation.expiresAt().isAfter(Instant.now())) throw ApiException.conflict("Invitation is no longer pending");
        if (accept) {
            jdbc.update("insert into memberships(user_id,project_id,project_role,membership_status,joined_at) values (?,?,?,'ACTIVE',now()) on conflict(user_id,project_id) do update set project_role=excluded.project_role,membership_status='ACTIVE',joined_at=now(),updated_at=now()",actor,projectId,invitation.role());
            jdbc.update("update project_invitations set status='ACCEPTED',accepted_by=?,responded_at=now() where id=?",actor,invitation.id());
        } else jdbc.update("update project_invitations set status='DECLINED',responded_at=now() where id=?",invitation.id());
        audit(projectId,actor,accept?"INVITATION_ACCEPTED":"INVITATION_DECLINED","Project invitation responded");
    }
    @Transactional
    public void revoke(UUID actor, UUID projectId, UUID invitationId) {
        requireLeader(actor,projectId);
        if (jdbc.update("update project_invitations set status='REVOKED',revoked_at=now() where id=? and project_id=? and status='PENDING'",invitationId,projectId)==0) throw ApiException.notFound("Pending invitation not found");
        audit(projectId,actor,"INVITATION_REVOKED","Project invitation revoked");
    }

    @Transactional(readOnly = true)
    public String requireMember(UUID actor, UUID projectId) {
        if (!projects.find(projectId).isPresent()) throw ApiException.notFound("Project not found");
        if (!projects.existsActiveMember(actor,projectId)) throw ApiException.forbidden("Active project membership required");
        return projects.role(actor,projectId).orElseThrow();
    }
    @Transactional(readOnly = true)
    public boolean isMember(UUID userId, UUID projectId) { return projects.existsActiveMember(userId, projectId); }
    @Transactional(readOnly = true)
    public String requireWritableMember(UUID userId,UUID projectId) {
        String role=requireMember(userId,projectId);
        if(!"ACTIVE".equals(project(projectId).status())) throw ApiException.conflict("Archived project cannot be changed");
        return role;
    }
    @Transactional(readOnly = true)
    public void requireLeader(UUID actor, UUID projectId) {
        if (!"LEADER".equals(requireMember(actor,projectId))) throw ApiException.forbidden("Project leader role required");
        if (!"ACTIVE".equals(project(projectId).status())) throw ApiException.conflict("Archived project cannot be changed");
    }
    private ProjectResponse project(UUID id) { return projects.find(id).orElseThrow(()->ApiException.notFound("Project not found")); }
    private void lockProject(UUID projectId) { jdbc.queryForObject("select id from projects where id=? for update",UUID.class,projectId); }
    private void audit(UUID projectId,UUID actor,String type,String description) { jdbc.update("insert into audit_events(project_id,actor_id,event_type,description) values (?,?,?,?)",projectId,actor,type,description); }
    private String randomToken() { byte[] bytes=new byte[32]; random.nextBytes(bytes); return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }
    private static String sha256(String value) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); } catch(Exception e) { throw new IllegalStateException(e); } }
    private static String clean(String value) { return value==null||value.isBlank()?null:value.trim(); }
    public record Member(UUID id,String username,String email,String fullname,String role,Instant joinedAt) { }
    private record Invite(UUID id,String email,String role,Instant expiresAt,String status) { }
}
