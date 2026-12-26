package com.taskmanager.orchestrator.notification.controller;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskmanager.orchestrator.common.dto.PageResponse;
import com.taskmanager.orchestrator.notification.service.NotificationService;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final NotificationService notifications;
    public NotificationController(NotificationService notifications) { this.notifications=notifications; }
    private static UUID user(JwtAuthenticationToken p) { return UUID.fromString(p.getToken().getSubject()); }
    @GetMapping public PageResponse<Map<String,Object>> list(JwtAuthenticationToken p,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="false") boolean unreadOnly) { return notifications.list(user(p),page,size,unreadOnly); }
    @PatchMapping("/{notificationId}/read") public ResponseEntity<Void> read(JwtAuthenticationToken p,@PathVariable UUID notificationId) { notifications.markRead(user(p),notificationId); return ResponseEntity.noContent().build(); }
    @PostMapping("/read-all") public Map<String,Integer> readAll(JwtAuthenticationToken p) { return Map.of("updated",notifications.markAllRead(user(p))); }
}
