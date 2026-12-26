package com.taskorchestrator.project;

import static com.taskorchestrator.project.ProjectDtos.Role.LEADER;

import com.taskorchestrator.common.ApiException;
import com.taskorchestrator.audit.AuditEventWriter;
import com.taskorchestrator.project.ProjectDtos.AddMemberRequest;
import com.taskorchestrator.project.ProjectDtos.CreateInvitationRequest;
import com.taskorchestrator.project.ProjectDtos.CreateProjectRequest;
import com.taskorchestrator.project.ProjectDtos.InvitationResponse;
import com.taskorchestrator.project.ProjectDtos.MemberResponse;
import com.taskorchestrator.project.ProjectDtos.ProjectResponse;
import com.taskorchestrator.project.ProjectDtos.Status;
import com.taskorchestrator.project.ProjectDtos.UpdateProjectRequest;
import com.taskorchestrator.project.ProjectDtos.UpdateRoleRequest;
import com.taskorchestrator.user.User;
import com.taskorchestrator.user.UserService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@Transactional(readOnly = true)
public class ProjectService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int INVITATION_TOKEN_BYTES = 32;
    private static final int INVITATION_LIFETIME_DAYS = 7;

    private final JdbcTemplate jdbc;
    private final UserService users;
    private final AuditEventWriter audit;

    public ProjectService(JdbcTemplate jdbc, UserService users, AuditEventWriter audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
    }

    @Transactional
    public ProjectResponse create(UUID actorId, CreateProjectRequest request) {
        requireActiveUser(actorId);
        String name = request.projectName().trim();
        if (!StringUtils.hasText(name)) {
            throw badRequest("INVALID_PROJECT_NAME", "Project name cannot be blank");
        }
        UUID projectId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO projects (id, project_name, description, created_by)
                VALUES (?, ?, ?, ?)
                """, projectId, name, cleanDescription(request.description()), actorId);
        jdbc.update("""
                INSERT INTO memberships (user_id, project_id, project_role, membership_status, joined_at)
                VALUES (?, ?, 'LEADER', 'ACTIVE', now())
                """, actorId, projectId);
            audit.record(projectId, null, actorId, "PROJECT_CREATED", "Created project: " + name,
                Map.of("projectName", name));
        return getProjectRow(projectId, actorId);
    }

    public List<ProjectResponse> list(UUID actorId) {
        requireActiveUser(actorId);
        return jdbc.query("""
                SELECT p.id, p.project_name, p.description, p.status, p.created_by,
                       m.project_role AS member_role, p.created_at, p.updated_at, p.archived_at
                FROM projects p
                JOIN memberships m ON m.project_id = p.id
                WHERE m.user_id = ? AND m.membership_status = 'ACTIVE'
                ORDER BY p.updated_at DESC, p.id
                """, (rs, row) -> projectResponse(rs), actorId);
    }

    public ProjectResponse get(UUID actorId, UUID projectId) {
        requireMembership(actorId, projectId);
        return getProjectRow(projectId, actorId);
    }

    public ProjectDtos.Role getActiveProjectMemberRole(UUID userId, UUID projectId) {
        requireActiveUser(userId);
        List<ProjectDtos.Role> roles = jdbc.query("""
                SELECT m.project_role
                FROM memberships m
                WHERE m.project_id = ? AND m.user_id = ? AND m.membership_status = 'ACTIVE'
                """, (rs, row) -> ProjectDtos.Role.valueOf(rs.getString(1)), projectId, userId);
        if (roles.isEmpty()) {
            throw notFound("PROJECT_NOT_FOUND", "Active project membership was not found");
        }
        return roles.getFirst();
    }

    public ProjectDtos.Role requireActiveProjectMember(UUID userId, UUID projectId) {
        ProjectDtos.Role role = getActiveProjectMemberRole(userId, projectId);
        requireProjectActive(projectId);
        return role;
    }

    @Transactional
    public ProjectResponse update(UUID actorId, UUID projectId, UpdateProjectRequest request) {
        requireLeader(actorId, projectId, true);
        if (request.projectName() == null && request.description() == null) {
            throw badRequest("EMPTY_UPDATE", "At least one project field is required");
        }
        ProjectResponse current = getProjectRow(projectId, actorId);
        String name = request.projectName() == null ? current.projectName() : request.projectName().trim();
        if (!StringUtils.hasText(name)) {
            throw badRequest("INVALID_PROJECT_NAME", "Project name cannot be blank");
        }
        String description = request.description() == null
                ? current.description() : cleanDescription(request.description());
        jdbc.update("UPDATE projects SET project_name = ?, description = ?, updated_at = now() WHERE id = ?",
                name, description, projectId);
        audit.record(projectId, null, actorId, "PROJECT_UPDATED", "Updated project: " + name,
            Map.of("projectName", name));
        return getProjectRow(projectId, actorId);
    }

    @Transactional
    public void archive(UUID actorId, UUID projectId) {
        requireLeader(actorId, projectId, true);
        jdbc.update("UPDATE projects SET status = 'ARCHIVED', archived_at = now(), updated_at = now() WHERE id = ?",
                projectId);
        audit.record(projectId, null, actorId, "PROJECT_ARCHIVED", "Archived project", Map.of());
    }

    public List<MemberResponse> listMembers(UUID actorId, UUID projectId) {
        requireMembership(actorId, projectId);
        return jdbc.query("""
                SELECT u.id, u.username, u.fullname, u.email, m.project_role, m.joined_at
                FROM memberships m JOIN users u ON u.id = m.user_id
                WHERE m.project_id = ? AND m.membership_status = 'ACTIVE'
                ORDER BY CASE m.project_role WHEN 'LEADER' THEN 0 ELSE 1 END, lower(u.username)
                """, (rs, row) -> new MemberResponse(rs.getObject("id", UUID.class), rs.getString("username"),
                rs.getString("fullname"), rs.getString("email"), ProjectDtos.Role.valueOf(rs.getString("project_role")),
                rs.getTimestamp("joined_at").toInstant()), projectId);
    }

    @Transactional
    public MemberResponse addMember(UUID actorId, UUID projectId, AddMemberRequest request) {
        requireLeader(actorId, projectId, true);
        User user = users.findActiveByEmail(normalizeEmail(request.email()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND",
                        "No active account exists for this email"));
        upsertMembership(user.getId(), projectId, request.role());
        audit.record(projectId, null, actorId, "PROJECT_MEMBER_ADDED", "Added project member",
            Map.of("userId", user.getId().toString(), "role", request.role().name()));
        return findMember(projectId, user.getId());
    }

    @Transactional
    public MemberResponse updateRole(UUID actorId, UUID projectId, UUID userId, UpdateRoleRequest request) {
        requireLeader(actorId, projectId, true);
        Membership member = getMembership(projectId, userId);
        if (!member.active()) {
            throw notFound("MEMBER_NOT_FOUND", "Active project member was not found");
        }
        if (member.role() == LEADER && request.role() != LEADER) {
            long leaders = countLeaders(projectId);
            if (leaders <= 1) {
                throw conflict("LAST_LEADER", "A project must have at least one active leader");
            }
        }
        jdbc.update("UPDATE memberships SET project_role = ?, updated_at = now() WHERE project_id = ? AND user_id = ?",
                request.role().name(), projectId, userId);
        audit.record(projectId, null, actorId, "PROJECT_MEMBER_ROLE_CHANGED", "Changed project member role",
            Map.of("userId", userId.toString(), "role", request.role().name()));
        return findMember(projectId, userId);
    }

    @Transactional
    public InvitationResponse createInvitation(UUID actorId, UUID projectId, CreateInvitationRequest request) {
        requireLeader(actorId, projectId, true);
        User actor = requireActiveUser(actorId);
        String email = normalizeEmail(request.email());
        User invitedUser = users.findActiveByEmail(email).orElse(null);
        if (invitedUser != null && invitedUser.getId().equals(actorId)) {
            throw conflict("ALREADY_MEMBER", "You are already an active project member");
        }
        if (invitedUser != null && getMembershipOrNull(projectId, invitedUser.getId()) != null
                && getMembership(projectId, invitedUser.getId()).active()) {
            throw conflict("ALREADY_MEMBER", "This user is already an active project member");
        }

        jdbc.update("""
                UPDATE project_invitations SET status = 'EXPIRED'
                WHERE project_id = ? AND lower(invited_email) = ? AND status = 'PENDING' AND expires_at <= now()
                """, projectId, email);
        String token = newToken();
        String hash = sha256(token);
        UUID invitationId = UUID.randomUUID();
        Instant expiresAt = Instant.now().plus(INVITATION_LIFETIME_DAYS, ChronoUnit.DAYS);
        try {
            jdbc.update("""
                    INSERT INTO project_invitations
                        (id, project_id, invited_email, invited_role, token_hash, invited_by, expires_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, invitationId, projectId, email, request.role().name(), hash, actor.getId(),
                    Timestamp.from(expiresAt));
        } catch (DuplicateKeyException exception) {
            throw conflict("INVITATION_PENDING", "A pending invitation already exists for this email");
        }
        audit.record(projectId, null, actorId, "PROJECT_INVITATION_CREATED", "Created project invitation",
            Map.of("invitationId", invitationId.toString(), "email", email, "role", request.role().name()));
        return new InvitationResponse(invitationId, projectId, email, request.role(), "PENDING", expiresAt, token);
    }

    @Transactional
    public void acceptInvitation(UUID actorId, UUID projectId, String token) {
        User actor = requireActiveUser(actorId);
        jdbc.query("SELECT id FROM projects WHERE id = ? FOR UPDATE", rs -> null, projectId);
        requireProjectActive(projectId);
        Invitation invitation = findInvitation(projectId, sha256(token), true);
        if (!normalizeEmail(actor.getEmail()).equals(invitation.email())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "INVITATION_EMAIL_MISMATCH",
                    "Invitation must be redeemed by an account with the invited email");
        }
        if (!invitation.expiresAt().isAfter(Instant.now())) {
            throw conflict("INVITATION_EXPIRED", "Invitation has expired");
        }
        Membership existing = getMembershipOrNull(projectId, actorId);
        if (existing != null && existing.active()) {
            throw conflict("ALREADY_MEMBER", "You are already an active project member");
        }
        jdbc.update("""
                UPDATE project_invitations
                SET status = 'ACCEPTED', accepted_by = ?, responded_at = now()
                WHERE id = ? AND status = 'PENDING'
                """, actorId, invitation.id());
        upsertMembership(actorId, projectId, invitation.role());
        audit.record(projectId, null, actorId, "PROJECT_INVITATION_ACCEPTED", "Accepted project invitation",
            Map.of("invitationId", invitation.id().toString()));
    }

    @Transactional
    public void declineInvitation(UUID actorId, UUID projectId, String token) {
        User actor = requireActiveUser(actorId);
        Invitation invitation = findInvitation(projectId, sha256(token), true);
        if (!normalizeEmail(actor.getEmail()).equals(invitation.email())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "INVITATION_EMAIL_MISMATCH",
                    "Invitation must be redeemed by an account with the invited email");
        }
        if (!invitation.expiresAt().isAfter(Instant.now())) {
            throw conflict("INVITATION_EXPIRED", "Invitation has expired");
        }
        jdbc.update("UPDATE project_invitations SET status = 'DECLINED', responded_at = now() WHERE id = ?",
                invitation.id());
        audit.record(projectId, null, actorId, "PROJECT_INVITATION_DECLINED", "Declined project invitation",
            Map.of("invitationId", invitation.id().toString()));
    }

    @Transactional
    public void revokeInvitation(UUID actorId, UUID projectId, UUID invitationId) {
        requireLeader(actorId, projectId, true);
        int updated = jdbc.update("""
                UPDATE project_invitations SET status = 'REVOKED', revoked_at = now()
                WHERE id = ? AND project_id = ? AND status = 'PENDING' AND expires_at > now()
                """, invitationId, projectId);
        if (updated == 0) {
            throw notFound("INVITATION_NOT_FOUND", "Pending invitation was not found");
        }
        audit.record(projectId, null, actorId, "PROJECT_INVITATION_REVOKED", "Revoked project invitation",
            Map.of("invitationId", invitationId.toString()));
    }

    private void upsertMembership(UUID userId, UUID projectId, ProjectDtos.Role role) {
        Membership existing = getMembershipOrNull(projectId, userId);
        if (existing == null) {
            jdbc.update("""
                    INSERT INTO memberships (user_id, project_id, project_role, membership_status, joined_at)
                    VALUES (?, ?, ?, 'ACTIVE', now())
                    """, userId, projectId, role.name());
        } else {
            jdbc.update("""
                    UPDATE memberships
                    SET project_role = ?, membership_status = 'ACTIVE', joined_at = now(), updated_at = now()
                    WHERE project_id = ? AND user_id = ?
                    """, role.name(), projectId, userId);
        }
    }

    private void requireLeader(UUID actorId, UUID projectId, boolean activeProject) {
        requireActiveUser(actorId);
        requireMembership(actorId, projectId);
        // Serialize mutations against archiving and leader changes for this project.
        jdbc.query("SELECT id FROM projects WHERE id = ? FOR UPDATE", rs -> null, projectId);
        if (activeProject) {
            requireProjectActive(projectId);
        }
        ProjectDtos.Role role = jdbc.query("""
                SELECT project_role FROM memberships
                WHERE project_id = ? AND user_id = ? AND membership_status = 'ACTIVE'
                """, rs -> rs.next() ? ProjectDtos.Role.valueOf(rs.getString(1)) : null, projectId, actorId);
        if (role != LEADER) {
            throw new ApiException(HttpStatus.FORBIDDEN, "PROJECT_LEADER_REQUIRED",
                    "An active project leader is required for this operation");
        }
    }

    private void requireMembership(UUID actorId, UUID projectId) {
        requireActiveUser(actorId);
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM memberships
                WHERE project_id = ? AND user_id = ? AND membership_status = 'ACTIVE'
                """, Integer.class, projectId, actorId);
        if (count == null || count == 0) {
            throw notFound("PROJECT_NOT_FOUND", "Project was not found");
        }
    }

    private void requireProjectActive(UUID projectId) {
        Integer count = jdbc.queryForObject("SELECT count(*) FROM projects WHERE id = ? AND status = 'ACTIVE'",
                Integer.class, projectId);
        if (count == null || count == 0) {
            throw notFound("PROJECT_NOT_FOUND", "Active project was not found");
        }
    }

    private User requireActiveUser(UUID userId) {
        return users.requireActive(userId);
    }

    private ProjectResponse getProjectRow(UUID projectId, UUID actorId) {
        List<ProjectResponse> rows = jdbc.query("""
                SELECT p.id, p.project_name, p.description, p.status, p.created_by,
                       m.project_role AS member_role, p.created_at, p.updated_at, p.archived_at
                FROM projects p JOIN memberships m ON m.project_id = p.id
                WHERE p.id = ? AND m.user_id = ? AND m.membership_status = 'ACTIVE'
                """, (rs, row) -> projectResponse(rs), projectId, actorId);
        if (rows.isEmpty()) {
            throw notFound("PROJECT_NOT_FOUND", "Project was not found");
        }
        return rows.getFirst();
    }

    private MemberResponse findMember(UUID projectId, UUID userId) {
        List<MemberResponse> members = jdbc.query("""
                SELECT u.id, u.username, u.fullname, u.email, m.project_role, m.joined_at
                FROM memberships m JOIN users u ON u.id = m.user_id
                WHERE m.project_id = ? AND m.user_id = ? AND m.membership_status = 'ACTIVE'
                """, (rs, row) -> new MemberResponse(rs.getObject("id", UUID.class), rs.getString("username"),
                rs.getString("fullname"), rs.getString("email"), ProjectDtos.Role.valueOf(rs.getString("project_role")),
                rs.getTimestamp("joined_at").toInstant()), projectId, userId);
        if (members.isEmpty()) {
            throw notFound("MEMBER_NOT_FOUND", "Active project member was not found");
        }
        return members.getFirst();
    }

    private Membership getMembership(UUID projectId, UUID userId) {
        Membership membership = getMembershipOrNull(projectId, userId);
        if (membership == null) {
            throw notFound("MEMBER_NOT_FOUND", "Project member was not found");
        }
        return membership;
    }

    private Membership getMembershipOrNull(UUID projectId, UUID userId) {
        List<Membership> memberships = jdbc.query("""
                SELECT project_role, membership_status FROM memberships WHERE project_id = ? AND user_id = ?
                """, (rs, row) -> new Membership(ProjectDtos.Role.valueOf(rs.getString("project_role")),
                "ACTIVE".equals(rs.getString("membership_status"))), projectId, userId);
        return memberships.isEmpty() ? null : memberships.getFirst();
    }

    private long countLeaders(UUID projectId) {
        Long count = jdbc.queryForObject("""
                SELECT count(*) FROM memberships
                WHERE project_id = ? AND membership_status = 'ACTIVE' AND project_role = 'LEADER'
                """, Long.class, projectId);
        return count == null ? 0 : count;
    }

    private Invitation findInvitation(UUID projectId, String tokenHash, boolean lock) {
        String sql = """
                SELECT id, invited_email, invited_role, status, expires_at
                FROM project_invitations WHERE project_id = ? AND token_hash = ?
                """ + (lock ? " FOR UPDATE" : "");
        List<Invitation> invitations = jdbc.query(sql, (rs, row) -> new Invitation(
                rs.getObject("id", UUID.class), rs.getString("invited_email"),
                ProjectDtos.Role.valueOf(rs.getString("invited_role")), rs.getString("status"),
                rs.getTimestamp("expires_at").toInstant()), projectId, tokenHash);
        if (invitations.isEmpty() || !"PENDING".equals(invitations.getFirst().status())) {
            throw notFound("INVITATION_NOT_FOUND", "Pending invitation was not found");
        }
        return invitations.getFirst();
    }

    private static ProjectResponse projectResponse(ResultSet rs) throws SQLException {
        return new ProjectResponse(rs.getObject("id", UUID.class), rs.getString("project_name"),
                rs.getString("description"), Status.valueOf(rs.getString("status")),
                rs.getObject("created_by", UUID.class), ProjectDtos.Role.valueOf(rs.getString("member_role")),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(),
                rs.getTimestamp("archived_at") == null ? null : rs.getTimestamp("archived_at").toInstant());
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String cleanDescription(String description) {
        if (description == null) {
            return null;
        }
        String cleaned = description.trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    private static String newToken() {
        byte[] bytes = new byte[INVITATION_TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private static ApiException badRequest(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    private static ApiException notFound(String code, String message) {
        return new ApiException(HttpStatus.NOT_FOUND, code, message);
    }

    private record Membership(ProjectDtos.Role role, boolean active) {
    }

    private record Invitation(UUID id, String email, ProjectDtos.Role role, String status, Instant expiresAt) {
    }
}
