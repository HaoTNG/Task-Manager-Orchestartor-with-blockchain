package com.taskmanager.orchestrator.common.dto;

import java.time.Instant;
import java.util.Map;

public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        Map<String, String> details) {
    public ApiErrorResponse {
        details = Map.copyOf(details);
    }
}
