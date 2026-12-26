package com.taskmanager.orchestrator.task.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.taskmanager.orchestrator.task.dto.request.*;
import com.taskmanager.orchestrator.task.dto.response.TaskResponse;

public interface TaskService {
	TaskResponse create(UUID actor, UUID projectId, TaskRequest request);
	List<TaskResponse> list(UUID actor, UUID projectId, String status, String priority, UUID assigneeId, UUID labelId);
	Map<String,Object> get(UUID actor, UUID taskId);
	TaskResponse update(UUID actor, UUID taskId, TaskRequest request);
	void delete(UUID actor, UUID taskId);
	void assign(UUID actor, UUID taskId, TaskAssignmentRequest request);
	TaskResponse claim(UUID actor, UUID taskId);
	void accept(UUID actor, UUID taskId);
	TaskResponse updateStatus(UUID actor, UUID taskId, TaskStatusRequest request);
	Map<String,Object> comment(UUID actor, UUID taskId, TaskCommentRequest request);
	Map<String,Object> submit(UUID actor, UUID taskId, SubmissionRequest request);
	Map<String,Object> review(UUID actor, UUID submissionId, ReviewSubmissionRequest request);
	Map<String,Object> createLabel(UUID actor, UUID projectId, String name, String color);
	List<Map<String,Object>> labels(UUID actor, UUID projectId);
	void addLabel(UUID actor, UUID taskId, UUID labelId);
	void removeLabel(UUID actor, UUID taskId, UUID labelId);
}
