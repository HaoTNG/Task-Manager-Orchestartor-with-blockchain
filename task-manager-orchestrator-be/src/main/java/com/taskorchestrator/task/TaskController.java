package com.taskorchestrator.task;

import com.taskorchestrator.task.TaskDtos.AssignMembersRequest;
import com.taskorchestrator.task.TaskDtos.CreateTaskRequest;
import com.taskorchestrator.task.TaskDtos.CreateSubmissionRequest;
import com.taskorchestrator.task.TaskDtos.Priority;
import com.taskorchestrator.task.TaskDtos.ReviewSubmissionRequest;
import com.taskorchestrator.task.TaskDtos.Status;
import com.taskorchestrator.task.TaskDtos.TaskDetailsResponse;
import com.taskorchestrator.task.TaskDtos.TaskResponse;
import com.taskorchestrator.task.TaskDtos.SubmissionResponse;
import com.taskorchestrator.task.TaskDtos.UpdateTaskRequest;
import com.taskorchestrator.task.TaskDtos.UpdateTaskStatusRequest;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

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
            @RequestParam(required = false) UUID assigneeId) {
        return tasks.list(userId(jwt), projectId, status, priority, assigneeId);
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

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}