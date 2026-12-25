package com.taskorchestrator.auth;

import com.taskorchestrator.common.ApiException;
import com.taskorchestrator.user.User;
import com.taskorchestrator.user.UserRepository;
import com.taskorchestrator.user.UserResponse;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@Transactional(readOnly = true)
public class AuthService {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokens;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtTokenService tokens) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String username = request.username().trim();
        String email = normalizeEmail(request.email());
        String fullname = request.fullname().trim();
        validatePasswordLength(request.password());
        if (!EMAIL_PATTERN.matcher(email).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EMAIL", "Email address is invalid");
        }
        if (!StringUtils.hasText(username) || !StringUtils.hasText(fullname)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PROFILE", "Username and full name cannot be blank");
        }
        if (users.existsByUsernameIgnoreCase(username)) {
            throw new ApiException(HttpStatus.CONFLICT, "USERNAME_TAKEN", "Username is already in use");
        }
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "Email is already in use");
        }
        User user = new User(username, email, fullname, passwordEncoder.encode(request.password()),
                normalizeOptional(request.phoneNumber()), normalizeOptional(request.address()));
        return UserResponse.from(users.save(user));
    }

    public AuthResponse login(LoginRequest request) {
        String identifier = request.identifier().trim();
        User user = users.findByEmailIgnoreCase(identifier)
                .or(() -> users.findByUsernameIgnoreCase(identifier))
                .filter(User::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                        "Email/username or password is incorrect"));
        validatePasswordLength(request.password());
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    "Email/username or password is incorrect");
        }
        JwtTokenService.IssuedToken issuedToken = tokens.issue(user);
        return new AuthResponse("Bearer", issuedToken.value(), issuedToken.expiresAt(), UserResponse.from(user));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeOptional(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private static void validatePasswordLength(String password) {
        int lengthInBytes = password.getBytes(StandardCharsets.UTF_8).length;
        if (lengthInBytes < 8 || lengthInBytes > 72) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PASSWORD_LENGTH",
                    "Password must contain between 8 and 72 UTF-8 bytes");
        }
    }
}
