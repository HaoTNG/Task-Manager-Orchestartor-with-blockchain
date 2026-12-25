package com.taskorchestrator.task;

import com.taskorchestrator.task.TaskDtos.AssignMembersRequest;
import com.taskorchestrator.task.TaskDtos.AttachmentResponse;
import com.taskorchestrator.task.TaskDtos.CommentResponse;
import com.taskorchestrator.task.TaskDtos.CreateTaskRequest;
import com.taskorchestrator.task.TaskDtos.CreateCommentRequest;
import com.taskorchestrator.task.TaskDtos.CreateLabelRequest;
import com.taskorchestrator.task.TaskDtos.CreateSubmissionRequest;
import com.taskorchestrator.task.TaskDtos.Priority;
import com.taskorchestrator.task.TaskDtos.ReviewSubmissionRequest;
import com.taskorchestrator.task.TaskDtos.Status;
import com.taskorchestrator.task.TaskDtos.TaskDetailsResponse;
import com.taskorchestrator.task.TaskDtos.TaskResponse;
import com.taskorchestrator.task.TaskDtos.LabelResponse;
import com.taskorchestrator.task.TaskDtos.SubmissionResponse;
import com.taskorchestrator.task.TaskDtos.UpdateTaskRequest;
import com.taskorchestrator.task.TaskDtos.UpdateTaskStatusRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
public class TaskController {

    private final TaskService tasks;

    public TaskController(TaskService tasks) {
        this.tasks = tasks;
    }

    @GetMapping("/projects/{projectId}/tasks")
    public List<TaskResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId,
            @RequestParam(required = false) Status status,
            @RequestParam(required = false) Priority priority,
            @RequestParam(required = false) UUID assigneeId,
            @RequestParam(required = false) UUID labelId) {
        return tasks.list(userId(jwt), projectId, status, priority, assigneeId, labelId);
    }

    @PostMapping("/projects/{projectId}/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskResponse create(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId,
            @Valid @RequestBody CreateTaskRequest request) {
        return tasks.create(userId(jwt), projectId, request);
    }

    @GetMapping("/tasks/{taskId}")
    public TaskDetailsResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID taskId) {
        return tasks.get(userId(jwt), taskId);
    }

    @PatchMapping("/tasks/{taskId}")
    public TaskResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID taskId,
            @Valid @RequestBody UpdateTaskRequest request) {
        return tasks.update(userId(jwt), taskId, request);
    }

    @DeleteMapping("/tasks/{taskId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID taskId) {
        tasks.delete(userId(jwt), taskId);
    }

    @PostMapping("/tasks/{taskId}/assignments")
    public TaskResponse assign(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID taskId,
            @Valid @RequestBody AssignMembersRequest request) {
        return tasks.assign(userId(jwt), taskId, request);
    }

    @PostMapping("/tasks/{taskId}/claim")
    public TaskResponse claim(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID taskId) {
        return tasks.claim(userId(jwt), taskId);
    }

    @PostMapping("/tasks/{taskId}/accept")
    public TaskResponse accept(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID taskId) {
        return tasks.accept(userId(jwt), taskId);
    }

    @PatchMapping("/tasks/{taskId}/status")
    public TaskResponse updateStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID taskId,
            @Valid @RequestBody UpdateTaskStatusRequest request) {
        return tasks.updateStatus(userId(jwt), taskId, request);
    }

    @PostMapping("/tasks/{taskId}/submissions")
    @ResponseStatus(HttpStatus.CREATED)
    public SubmissionResponse submit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID taskId,
            @Valid @RequestBody CreateSubmissionRequest request) {
        return tasks.submit(userId(jwt), taskId, request);
    }

    @PostMapping("/submissions/{submissionId}/review")
    public SubmissionResponse review(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID submissionId,
            @Valid @RequestBody ReviewSubmissionRequest request) {
        return tasks.review(userId(jwt), submissionId, request);
    }

    @PostMapping("/tasks/{taskId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse addComment(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID taskId,
            @Valid @RequestBody CreateCommentRequest request) {
        return tasks.addComment(userId(jwt), taskId, request);
    }

    @GetMapping("/projects/{projectId}/labels")
    public List<LabelResponse> listLabels(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId) {
        return tasks.listLabels(userId(jwt), projectId);
    }

    @PostMapping("/projects/{projectId}/labels")
    @ResponseStatus(HttpStatus.CREATED)
    public LabelResponse createLabel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId,
            @Valid @RequestBody CreateLabelRequest request) {
        return tasks.createLabel(userId(jwt), projectId, request);
    }

    @PostMapping("/tasks/{taskId}/labels/{labelId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addLabel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID taskId, @PathVariable UUID labelId) {
        tasks.addLabel(userId(jwt), taskId, labelId);
    }

    @DeleteMapping("/tasks/{taskId}/labels/{labelId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeLabel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID taskId, @PathVariable UUID labelId) {
        tasks.removeLabel(userId(jwt), taskId, labelId);
    }

    @PostMapping(value = "/tasks/{taskId}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public AttachmentResponse uploadTaskAttachment(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID taskId,
            @RequestPart("file") MultipartFile file) {
        return tasks.uploadTaskAttachment(userId(jwt), taskId, file);
    }

    @PostMapping(value = "/submissions/{submissionId}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public AttachmentResponse uploadSubmissionAttachment(@AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID submissionId, @RequestPart("file") MultipartFile file) {
        return tasks.uploadSubmissionAttachment(userId(jwt), submissionId, file);
    }

    @GetMapping("/attachments/{attachmentId}/download")
    public ResponseEntity<byte[]> downloadAttachment(@AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID attachmentId) {
        TaskService.AttachmentDownload download = tasks.downloadAttachment(userId(jwt), attachmentId);
        MediaType contentType;
        try {
            contentType = MediaType.parseMediaType(download.contentType());
        } catch (IllegalArgumentException exception) {
            contentType = MediaType.APPLICATION_OCTET_STREAM;
        }
        return ResponseEntity.ok().contentType(contentType)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(download.fileName(), StandardCharsets.UTF_8).build().toString())
                .body(download.content());
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}