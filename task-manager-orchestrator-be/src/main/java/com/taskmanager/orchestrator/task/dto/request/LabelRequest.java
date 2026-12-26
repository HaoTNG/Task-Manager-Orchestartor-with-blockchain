package com.taskmanager.orchestrator.task.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LabelRequest(@NotBlank @Size(max = 60) String name, @Size(max = 16) String color) { }
