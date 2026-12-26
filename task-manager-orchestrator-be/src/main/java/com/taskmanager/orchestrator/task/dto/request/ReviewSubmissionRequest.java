package com.taskmanager.orchestrator.task.dto.request;

import jakarta.validation.constraints.Size;

public record ReviewSubmissionRequest(boolean approved, @Size(max = 5000) String comment) { }
