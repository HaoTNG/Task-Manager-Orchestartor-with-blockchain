package com.taskmanager.orchestrator.auth.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.taskmanager.orchestrator.auth.dto.request.LoginRequest;
import com.taskmanager.orchestrator.auth.dto.request.RegisterRequest;
import com.taskmanager.orchestrator.auth.dto.response.AuthResponse;
import com.taskmanager.orchestrator.auth.service.AuthService;
import com.taskmanager.orchestrator.user.UserResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/auth")
@Validated
public class AuthController {
	private final AuthService authService;

	public AuthController(AuthService authService) { this.authService = authService; }

	@PostMapping("/register")
	public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
	}

	@PostMapping("/login")
	public AuthResponse login(@Valid @RequestBody LoginRequest request) { return authService.login(request); }

	@PostMapping("/logout")
	public ResponseEntity<Void> logout() { return ResponseEntity.noContent().build(); }
}
