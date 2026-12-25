package com.taskorchestrator.project;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class ProjectDtos {

    private ProjectDtos() {
    }

    public enum Role {
        LEADER,
        MEMBER
    }

    public enum Status {
        ACTIVE,
        ARCHIVED
    }

    public record CreateProjectRequest(
            @NotBlank @Size(max = 160) String projectName,
            @Size(max = 10000) String description) {
    }

    public record UpdateProjectRequest(
            @Size(max = 160) String projectName,
            @Size(max = 10000) String description) {
    }

    public record AddMemberRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull Role role) {
    }

    public record UpdateRoleRequest(@NotNull Role role) {
    }

    public record CreateInvitationRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull Role role) {
    }

    public record InvitationResponse(
            UUID id,
            UUID projectId,
            String email,
            Role role,
            String status,
            Instant expiresAt,
            String token) {
    }

    public record RedeemInvitationRequest(@NotBlank String token) {
    }

    public record ProjectResponse(
            UUID id,
            String projectName,
            String description,
            Status status,
            UUID createdBy,
            Role currentUserRole,
            Instant createdAt,
            Instant updatedAt,
            Instant archivedAt) {
    }

    public record MemberResponse(
            UUID userId,
            String username,
            String fullname,
            String email,
            Role role,
            Instant joinedAt) {
    }
}
