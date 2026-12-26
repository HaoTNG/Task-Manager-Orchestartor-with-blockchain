package com.taskmanager.orchestrator.user.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.taskmanager.orchestrator.auth.dto.request.ChangePasswordRequest;
import com.taskmanager.orchestrator.user.UserResponse;
import com.taskmanager.orchestrator.user.dto.request.UpdateProfileRequest;
import com.taskmanager.orchestrator.user.service.UserService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/users/me")
@Validated
public class UserController {
    private final UserService users;
    public UserController(UserService users) { this.users = users; }

    @GetMapping
    public UserResponse get(JwtAuthenticationToken principal) { return users.get(userId(principal)); }

    @PatchMapping
    public UserResponse update(JwtAuthenticationToken principal, @Valid @RequestBody UpdateProfileRequest request) {
        return users.update(userId(principal), request);
    }

    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(JwtAuthenticationToken principal, @Valid @RequestBody ChangePasswordRequest request) {
        users.changePassword(userId(principal), request);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public ResponseEntity<Void> deactivate(JwtAuthenticationToken principal) {
        users.deactivate(userId(principal));
        return ResponseEntity.noContent().build();
    }

    private static UUID userId(JwtAuthenticationToken principal) { return UUID.fromString(principal.getToken().getSubject()); }
}
