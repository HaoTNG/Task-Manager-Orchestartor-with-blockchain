package com.taskmanager.orchestrator.task.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TaskCommentRequest(@NotBlank @Size(max = 5000) String content) { }
