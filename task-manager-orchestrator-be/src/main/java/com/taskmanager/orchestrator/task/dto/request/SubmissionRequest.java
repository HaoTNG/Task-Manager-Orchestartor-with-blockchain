package com.taskmanager.orchestrator.task.dto.request;

import jakarta.validation.constraints.Size;

public record SubmissionRequest(@Size(max = 10000) String resultDescription) { }
