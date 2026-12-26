package com.taskmanager.orchestrator.auth.service;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskmanager.orchestrator.auth.dto.request.LoginRequest;
import com.taskmanager.orchestrator.auth.dto.request.RegisterRequest;
import com.taskmanager.orchestrator.auth.dto.response.AuthResponse;
import com.taskmanager.orchestrator.common.exception.ApiException;
import com.taskmanager.orchestrator.user.repository.UserRepository;
import com.taskmanager.orchestrator.user.model.entity.User;
import com.taskmanager.orchestrator.user.UserResponse;

@Service
public class AuthService {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtTokenService tokens;

    public AuthService(UserRepository users, PasswordEncoder passwords, JwtTokenService tokens) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String username = normalize(request.username());
        String email = normalize(request.email());
        if (users.existsByUsernameOrEmail(username, email)) {
            throw ApiException.conflict("Username or email is already registered");
        }
        if (request.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Password must not exceed 72 UTF-8 bytes");
        }
        Instant now = Instant.now();
        User user = new User(UUID.randomUUID(), username, email, request.fullname().trim(), passwords.encode(request.password()),
                clean(request.phoneNumber()), clean(request.address()), true, now, now);
        try {
            return JwtTokenService.toResponse(users.saveAndFlush(user));
        } catch (org.springframework.dao.DataIntegrityViolationException exception) {
            throw ApiException.conflict("Username or email is already registered");
        }
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        User user = users.findByIdentifier(normalize(request.identifier()))
                .filter(User::isActive)
                .filter(found -> passwords.matches(request.password(), found.getPasswordHash()))
                .orElseThrow(() -> ApiException.unauthorized("Invalid username/email or password"));
        return tokens.issue(user);
    }

    private static String normalize(String value) { return value.trim().toLowerCase(Locale.ROOT); }
    private static String clean(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
