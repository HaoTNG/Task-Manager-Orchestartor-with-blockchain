package com.taskmanager.orchestrator.project.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.taskmanager.orchestrator.project.dto.request.InvitationRequest;
import com.taskmanager.orchestrator.project.dto.request.InvitationTokenRequest;
import com.taskmanager.orchestrator.project.dto.request.MemberRequest;
import com.taskmanager.orchestrator.project.dto.request.ProjectRequest;
import com.taskmanager.orchestrator.project.dto.request.RoleRequest;
import com.taskmanager.orchestrator.project.dto.response.InvitationResponse;
import com.taskmanager.orchestrator.project.dto.response.ProjectResponse;
import com.taskmanager.orchestrator.project.service.ProjectService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/projects")
@Validated
public class ProjectController {
    private final ProjectService projects;
    public ProjectController(ProjectService projects) { this.projects = projects; }
    private static UUID actor(JwtAuthenticationToken principal) { return UUID.fromString(principal.getToken().getSubject()); }

    @GetMapping public List<ProjectResponse> list(JwtAuthenticationToken p) { return projects.list(actor(p)); }
    @PostMapping public ResponseEntity<ProjectResponse> create(JwtAuthenticationToken p,@Valid @RequestBody ProjectRequest r) { return ResponseEntity.status(HttpStatus.CREATED).body(projects.create(actor(p),r)); }
    @GetMapping("/{projectId}") public ProjectResponse get(JwtAuthenticationToken p,@PathVariable UUID projectId) { return projects.get(actor(p),projectId); }
    @PatchMapping("/{projectId}") public ProjectResponse update(JwtAuthenticationToken p,@PathVariable UUID projectId,@Valid @RequestBody ProjectRequest r) { return projects.update(actor(p),projectId,r); }
    @PostMapping("/{projectId}/archive") public ResponseEntity<Void> archive(JwtAuthenticationToken p,@PathVariable UUID projectId) { projects.archive(actor(p),projectId); return ResponseEntity.noContent().build(); }
    @GetMapping("/{projectId}/members") public List<ProjectService.Member> members(JwtAuthenticationToken p,@PathVariable UUID projectId) { return projects.members(actor(p),projectId); }
    @PostMapping("/{projectId}/members") public ResponseEntity<ProjectService.Member> addMember(JwtAuthenticationToken p,@PathVariable UUID projectId,@Valid @RequestBody MemberRequest r) { return ResponseEntity.status(HttpStatus.CREATED).body(projects.addMember(actor(p),projectId,r.email())); }
    @PatchMapping("/{projectId}/members/{userId}/role") public ResponseEntity<Void> role(JwtAuthenticationToken p,@PathVariable UUID projectId,@PathVariable UUID userId,@Valid @RequestBody RoleRequest r) { projects.changeRole(actor(p),projectId,userId,r.role()); return ResponseEntity.noContent().build(); }
    @PostMapping("/{projectId}/invitations") public ResponseEntity<InvitationResponse> invite(JwtAuthenticationToken p,@PathVariable UUID projectId,@Valid @RequestBody InvitationRequest r) { return ResponseEntity.status(HttpStatus.CREATED).body(projects.invite(actor(p),projectId,r)); }
    @PostMapping("/{projectId}/invitations/accept") public ResponseEntity<Void> accept(JwtAuthenticationToken p,@PathVariable UUID projectId,@Valid @RequestBody InvitationTokenRequest r) { projects.respondToInvitation(actor(p),projectId,r.token(),true); return ResponseEntity.noContent().build(); }
    @PostMapping("/{projectId}/invitations/decline") public ResponseEntity<Void> decline(JwtAuthenticationToken p,@PathVariable UUID projectId,@Valid @RequestBody InvitationTokenRequest r) { projects.respondToInvitation(actor(p),projectId,r.token(),false); return ResponseEntity.noContent().build(); }
    @DeleteMapping("/{projectId}/invitations/{invitationId}") public ResponseEntity<Void> revoke(JwtAuthenticationToken p,@PathVariable UUID projectId,@PathVariable UUID invitationId) { projects.revoke(actor(p),projectId,invitationId); return ResponseEntity.noContent().build(); }
}
