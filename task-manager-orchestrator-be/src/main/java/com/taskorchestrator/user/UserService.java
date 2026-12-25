package com.taskorchestrator.user;

import com.taskorchestrator.auth.ChangePasswordRequest;
import com.taskorchestrator.common.ApiException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    public User requireActive(UUID id) {
        return users.findByIdAndActiveTrue(id)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "USER_INACTIVE", "Account is unavailable"));
    }

    public Optional<User> findActiveByEmail(String email) {
        return users.findByEmailIgnoreCase(email).filter(User::isActive);
    }

    public UserResponse getProfile(UUID id) {
        return UserResponse.from(requireActive(id));
    }

    @Transactional
    public UserResponse updateProfile(UUID id, UpdateProfileRequest request) {
        User user = requireActive(id);
        if (request.fullname() == null && request.phoneNumber() == null && request.address() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_UPDATE", "At least one editable field is required");
        }
        String fullname = request.fullname() == null ? user.getFullname() : request.fullname().trim();
        if (!StringUtils.hasText(fullname)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_FULLNAME", "Full name cannot be blank");
        }
        user.updateProfile(fullname,
                request.phoneNumber() == null ? user.getPhoneNumber() : request.phoneNumber().trim(),
                request.address() == null ? user.getAddress() : request.address().trim());
        return UserResponse.from(users.save(user));
    }

    @Transactional
    public void changePassword(UUID id, ChangePasswordRequest request) {
        User user = requireActive(id);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CURRENT_PASSWORD_INVALID", "Current password is incorrect");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_UNCHANGED", "New password must differ from current password");
        }
        user.updatePassword(passwordEncoder.encode(request.newPassword()));
        users.save(user);
    }

    @Transactional
    public void deactivate(UUID id) {
        User user = requireActive(id);
        user.deactivate(Instant.now());
        users.save(user);
    }
}
