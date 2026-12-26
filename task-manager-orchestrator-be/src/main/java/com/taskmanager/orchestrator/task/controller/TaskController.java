package com.taskmanager.orchestrator.task.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskmanager.orchestrator.task.dto.request.*;
import com.taskmanager.orchestrator.task.dto.response.TaskResponse;
import com.taskmanager.orchestrator.task.service.TaskService;
import com.taskmanager.orchestrator.storage.AttachmentService;
import org.springframework.web.multipart.MultipartFile;

import jakarta.validation.Valid;

@RestController
@Validated
public class TaskController {
	private final TaskService tasks;
	private final AttachmentService attachments;
	public TaskController(TaskService tasks,AttachmentService attachments) { this.tasks = tasks;this.attachments=attachments; }
	private static UUID actor(JwtAuthenticationToken p) { return UUID.fromString(p.getToken().getSubject()); }

	@GetMapping("/api/v1/projects/{projectId}/tasks")
	public List<TaskResponse> list(JwtAuthenticationToken p,@PathVariable UUID projectId,
								   @RequestParam(required=false) String status,
								   @RequestParam(required=false) String priority,
								   @RequestParam(required=false) UUID assigneeId,
								   @RequestParam(required=false) UUID labelId) {
		return tasks.list(actor(p),projectId,status,priority,assigneeId,labelId);
	}
	@PostMapping("/api/v1/projects/{projectId}/tasks")
	public ResponseEntity<TaskResponse> create(JwtAuthenticationToken p,@PathVariable UUID projectId,@Valid @RequestBody TaskRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(tasks.create(actor(p),projectId,request));
	}
	@GetMapping("/api/v1/tasks/{taskId}") public Map<String,Object> get(JwtAuthenticationToken p,@PathVariable UUID taskId) { return tasks.get(actor(p),taskId); }
	@PatchMapping("/api/v1/tasks/{taskId}") public TaskResponse update(JwtAuthenticationToken p,@PathVariable UUID taskId,@Valid @RequestBody TaskRequest request) { return tasks.update(actor(p),taskId,request); }
	@DeleteMapping("/api/v1/tasks/{taskId}") public ResponseEntity<Void> delete(JwtAuthenticationToken p,@PathVariable UUID taskId) { tasks.delete(actor(p),taskId); return ResponseEntity.noContent().build(); }
	@PatchMapping("/api/v1/tasks/{taskId}/status") public TaskResponse status(JwtAuthenticationToken p,@PathVariable UUID taskId,@Valid @RequestBody TaskStatusRequest request) { return tasks.updateStatus(actor(p),taskId,request); }
	@PostMapping("/api/v1/tasks/{taskId}/assignments") public ResponseEntity<Void> assign(JwtAuthenticationToken p,@PathVariable UUID taskId,@Valid @RequestBody TaskAssignmentRequest request) { tasks.assign(actor(p),taskId,request); return ResponseEntity.noContent().build(); }
	@PostMapping("/api/v1/tasks/{taskId}/claim") public TaskResponse claim(JwtAuthenticationToken p,@PathVariable UUID taskId) { return tasks.claim(actor(p),taskId); }
	@PostMapping("/api/v1/tasks/{taskId}/accept") public ResponseEntity<Void> accept(JwtAuthenticationToken p,@PathVariable UUID taskId) { tasks.accept(actor(p),taskId); return ResponseEntity.noContent().build(); }
	@PostMapping("/api/v1/tasks/{taskId}/comments") public ResponseEntity<Map<String,Object>> comment(JwtAuthenticationToken p,@PathVariable UUID taskId,@Valid @RequestBody TaskCommentRequest request) { return ResponseEntity.status(HttpStatus.CREATED).body(tasks.comment(actor(p),taskId,request)); }
	@GetMapping("/api/v1/projects/{projectId}/labels") public List<Map<String,Object>> labels(JwtAuthenticationToken p,@PathVariable UUID projectId) { return tasks.labels(actor(p),projectId); }
	@PostMapping("/api/v1/projects/{projectId}/labels") public ResponseEntity<Map<String,Object>> createLabel(JwtAuthenticationToken p,@PathVariable UUID projectId,@Valid @RequestBody LabelRequest request) { return ResponseEntity.status(HttpStatus.CREATED).body(tasks.createLabel(actor(p),projectId,request.name(),request.color())); }
	@PostMapping("/api/v1/tasks/{taskId}/labels/{labelId}") public ResponseEntity<Void> addLabel(JwtAuthenticationToken p,@PathVariable UUID taskId,@PathVariable UUID labelId) { tasks.addLabel(actor(p),taskId,labelId); return ResponseEntity.noContent().build(); }
	@DeleteMapping("/api/v1/tasks/{taskId}/labels/{labelId}") public ResponseEntity<Void> removeLabel(JwtAuthenticationToken p,@PathVariable UUID taskId,@PathVariable UUID labelId) { tasks.removeLabel(actor(p),taskId,labelId); return ResponseEntity.noContent().build(); }
	@PostMapping("/api/v1/tasks/{taskId}/submissions") public ResponseEntity<Map<String,Object>> submit(JwtAuthenticationToken p,@PathVariable UUID taskId,@Valid @RequestBody SubmissionRequest request) { return ResponseEntity.status(HttpStatus.CREATED).body(tasks.submit(actor(p),taskId,request)); }
	@PostMapping("/api/v1/submissions/{submissionId}/review") public Map<String,Object> review(JwtAuthenticationToken p,@PathVariable UUID submissionId,@Valid @RequestBody ReviewSubmissionRequest request) { return tasks.review(actor(p),submissionId,request); }
	@PostMapping(value="/api/v1/tasks/{taskId}/attachments",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<Map<String,Object>> uploadTaskAttachment(JwtAuthenticationToken p,@PathVariable UUID taskId,@org.springframework.web.bind.annotation.RequestPart("file") MultipartFile file) { return ResponseEntity.status(HttpStatus.CREATED).body(attachments.uploadTask(actor(p),taskId,file)); }
	@PostMapping(value="/api/v1/submissions/{submissionId}/attachments",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<Map<String,Object>> uploadSubmissionAttachment(JwtAuthenticationToken p,@PathVariable UUID submissionId,@org.springframework.web.bind.annotation.RequestPart("file") MultipartFile file) { return ResponseEntity.status(HttpStatus.CREATED).body(attachments.uploadSubmission(actor(p),submissionId,file)); }
	@GetMapping("/api/v1/attachments/{attachmentId}/download")
	public ResponseEntity<FileSystemResource> download(JwtAuthenticationToken p,@PathVariable UUID attachmentId) {
		var file=attachments.download(actor(p),attachmentId);
		MediaType type; try { type=MediaType.parseMediaType(file.contentType()); } catch(Exception ignored) { type=MediaType.APPLICATION_OCTET_STREAM; }
		return ResponseEntity.ok().contentType(type).header(HttpHeaders.CONTENT_DISPOSITION,org.springframework.http.ContentDisposition.attachment().filename(file.fileName(),java.nio.charset.StandardCharsets.UTF_8).build().toString()).body(new FileSystemResource(file.path()));
	}
}
