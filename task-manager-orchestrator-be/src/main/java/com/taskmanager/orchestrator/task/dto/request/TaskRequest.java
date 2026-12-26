package com.taskmanager.orchestrator.task.dto.request;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TaskRequest(@NotBlank @Size(max = 200) String title, @Size(max = 10000) String description,
						  UUID parentTaskId, @Pattern(regexp = "LOW|MEDIUM|HIGH|URGENT") String priority,
						  Instant deadline, Integer storyPoint, List<UUID> assigneeIds) { }
