package com.taskorchestrator.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record NotificationResponse(
            UUID id,
            UUID projectId,
            UUID taskId,
            String type,
            String title,
            String content,
            boolean read,
            Instant createdAt,
            Instant readAt) {
    }

    public record NotificationPage(List<NotificationResponse> content, int page, int size,
            long totalElements, int totalPages) {
    }
}
