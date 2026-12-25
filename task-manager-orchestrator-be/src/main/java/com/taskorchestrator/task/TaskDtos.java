package com.taskorchestrator.task;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public final class TaskDtos {

    private TaskDtos() {
    }

    public enum Priority {
        LOW,
        MEDIUM,
        HIGH,
        URGENT
    }

    public enum Status {
        BACKLOG,
        TODO,
        IN_PROGRESS,
        IN_REVIEW,
        DONE
    }

    public record CreateTaskRequest(
            UUID parentTaskId,
            @NotBlank @Size(max = 200) String title,
            @Size(max = 10000) String description,
            Priority priority,
            Instant deadline,
            Integer storyPoint) {
    }

    public record UpdateTaskRequest(
            @Size(max = 200) String title,
            @Size(max = 10000) String description,
            Priority priority,
            Instant deadline,
            boolean clearDeadline,
            Integer storyPoint,
            boolean clearStoryPoint) {
    }

    public record UpdateTaskStatusRequest(@NotNull Status status) {
    }

    public record AssignMembersRequest(@NotEmpty @Size(max = 50) List<@NotNull UUID> userIds) {
    }

    public record CreateSubmissionRequest(@Size(max = 10000) String resultDescription) {
    }

        public record CreateCommentRequest(@NotBlank @Size(max = 10000) String content) {
        }

        public record CreateLabelRequest(@NotBlank @Size(max = 60) String name, @Size(max = 16) String color) {
        }

    public record ReviewSubmissionRequest(
            @NotNull Boolean approved,
            @Size(max = 10000) String reviewComment) {
    }

    public record TaskResponse(
            UUID id,
            UUID projectId,
            UUID parentTaskId,
            String title,
            String description,
            Priority priority,
            Status status,
            Instant deadline,
            Integer storyPoint,
            UUID createdBy,
            Instant createdAt,
            Instant updatedAt,
            Instant completedAt,
            long version) {
    }

    public record AssignmentResponse(
            UUID id,
            UUID assignedTo,
            UUID assignedBy,
            String acceptanceStatus,
            String assignmentStatus,
            Instant assignedAt,
            Instant acceptedAt) {
    }

    public record TaskDetailsResponse(
            TaskResponse task,
            List<AssignmentResponse> assignments,
            List<TaskResponse> subtasks,
            List<SubmissionResponse> submissions,
            List<CommentResponse> comments,
            List<LabelResponse> labels,
            List<AttachmentResponse> attachments) {
    }

    public record CommentResponse(UUID id, UUID taskId, UUID userId, String content, Instant createdAt) {
    }

    public record LabelResponse(UUID id, UUID projectId, String name, String color, Instant createdAt) {
    }

    public record AttachmentResponse(UUID id, UUID taskId, UUID submissionId, String fileName, String contentType,
            long fileSize, UUID uploadedBy, Instant uploadedAt, String downloadUrl) {
    }

    public record SubmissionResponse(
            UUID id,
            UUID taskId,
            UUID submittedBy,
            String resultDescription,
            String approvalStatus,
            UUID reviewedBy,
            String reviewComment,
            Instant submittedAt,
            Instant reviewedAt,
            List<ContributionAwardResponse> contributionAwards,
            List<AttachmentResponse> attachments) {
    }

    public record ContributionAwardResponse(
            UUID userId,
            BigDecimal awardedStoryPoints,
            Instant awardedAt) {
    }
}