package com.taskorchestrator.project;

import com.taskorchestrator.project.ProjectDtos.AddMemberRequest;
import com.taskorchestrator.project.ProjectDtos.CreateInvitationRequest;
import com.taskorchestrator.project.ProjectDtos.CreateProjectRequest;
import com.taskorchestrator.project.ProjectDtos.InvitationResponse;
import com.taskorchestrator.project.ProjectDtos.MemberResponse;
import com.taskorchestrator.project.ProjectDtos.ProjectResponse;
import com.taskorchestrator.project.ProjectDtos.RedeemInvitationRequest;
import com.taskorchestrator.project.ProjectDtos.UpdateProjectRequest;
import com.taskorchestrator.project.ProjectDtos.UpdateRoleRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ProjectController {

    private final ProjectService projects;

    public ProjectController(ProjectService projects) {
        this.projects = projects;
    }

    @GetMapping("/projects")
    public List<ProjectResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return projects.list(userId(jwt));
    }

    @PostMapping("/projects")
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateProjectRequest request) {
        return projects.create(userId(jwt), request);
    }

    @GetMapping("/projects/{projectId}")
    public ProjectResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId) {
        return projects.get(userId(jwt), projectId);
    }

    @PatchMapping("/projects/{projectId}")
    public ProjectResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId,
            @Valid @RequestBody UpdateProjectRequest request) {
        return projects.update(userId(jwt), projectId, request);
    }

    @PostMapping("/projects/{projectId}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archive(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId) {
        projects.archive(userId(jwt), projectId);
    }

    @GetMapping("/projects/{projectId}/members")
    public List<MemberResponse> members(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId) {
        return projects.listMembers(userId(jwt), projectId);
    }

    @PostMapping("/projects/{projectId}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public MemberResponse addMember(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId,
            @Valid @RequestBody AddMemberRequest request) {
        return projects.addMember(userId(jwt), projectId, request);
    }

    @PatchMapping("/projects/{projectId}/members/{userId}/role")
    public MemberResponse updateRole(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId,
            @PathVariable UUID userId, @Valid @RequestBody UpdateRoleRequest request) {
        return projects.updateRole(userId(jwt), projectId, userId, request);
    }

    @PostMapping("/projects/{projectId}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public InvitationResponse createInvitation(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId,
            @Valid @RequestBody CreateInvitationRequest request) {
        return projects.createInvitation(userId(jwt), projectId, request);
    }

    @PostMapping("/projects/{projectId}/invitations/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acceptInvitation(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId,
            @Valid @RequestBody RedeemInvitationRequest request) {
        projects.acceptInvitation(userId(jwt), projectId, request.token());
    }

    @PostMapping("/projects/{projectId}/invitations/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void declineInvitation(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId,
            @Valid @RequestBody RedeemInvitationRequest request) {
        projects.declineInvitation(userId(jwt), projectId, request.token());
    }

    @DeleteMapping("/projects/{projectId}/invitations/{invitationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeInvitation(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId,
            @PathVariable UUID invitationId) {
        projects.revokeInvitation(userId(jwt), projectId, invitationId);
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
