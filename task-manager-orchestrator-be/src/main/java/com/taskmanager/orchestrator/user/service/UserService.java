package com.taskmanager.orchestrator.user.service;

import java.time.Instant;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskmanager.orchestrator.auth.dto.request.ChangePasswordRequest;
import com.taskmanager.orchestrator.common.exception.ApiException;
import com.taskmanager.orchestrator.user.UserResponse;
import com.taskmanager.orchestrator.user.dto.request.UpdateProfileRequest;
import com.taskmanager.orchestrator.user.model.entity.User;
import com.taskmanager.orchestrator.user.repository.UserRepository;

@Service
public class UserService {
    private final UserRepository users;
    private final PasswordEncoder passwords;

    public UserService(UserRepository users, PasswordEncoder passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    @Transactional(readOnly = true)
    public UserResponse get(UUID id) { return response(activeUser(id)); }

    @Transactional
    public UserResponse update(UUID id, UpdateProfileRequest request) {
        User user = activeUser(id);
        user.updateProfile(request.fullname() == null ? user.getFullname() : request.fullname().trim(),
                request.phoneNumber() == null ? user.getPhoneNumber() : clean(request.phoneNumber()),
                request.address() == null ? user.getAddress() : clean(request.address()));
        return response(users.save(user));
    }

    @Transactional
    public void changePassword(UUID id, ChangePasswordRequest request) {
        User user = activeUser(id);
        if (!passwords.matches(request.currentPassword(), user.getPasswordHash())) {
            throw ApiException.unauthorized("Current password is incorrect");
        }
        if (request.newPassword().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Password must not exceed 72 UTF-8 bytes");
        }
        user.changePassword(passwords.encode(request.newPassword()));
        users.save(user);
    }

    @Transactional
    public void deactivate(UUID id) {
        User user = activeUser(id);
        user.deactivate(Instant.now());
        users.save(user);
    }

    @Transactional(readOnly = true)
    public User activeUser(UUID id) {
        return users.findByIdAndActiveTrue(id).orElseThrow(() -> ApiException.notFound("User not found"));
    }

    private static UserResponse response(User u) {
        return new UserResponse(u.getId(), u.getUsername(), u.getEmail(), u.getFullname(), u.getPhoneNumber(), u.getAddress(), u.getCreatedAt());
    }
    private static String clean(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
