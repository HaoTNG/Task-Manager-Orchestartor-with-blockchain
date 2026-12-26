package com.taskmanager.orchestrator.project.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ProjectRequest(@NotBlank @Size(max = 160) String projectName, @Size(max = 4000) String description) { }
