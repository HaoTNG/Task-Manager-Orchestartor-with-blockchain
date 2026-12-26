package com.taskmanager.orchestrator.auth.service;

import java.time.Instant;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;

import com.taskmanager.orchestrator.auth.dto.response.AuthResponse;
import com.taskmanager.orchestrator.user.model.entity.User;
import com.taskmanager.orchestrator.user.UserResponse;

@Service
public class JwtTokenService {
    private static final String ISSUER = "task-manager-orchestrator";
    private final JwtEncoder encoder;
    private final long expirationMillis;

    public JwtTokenService(JwtEncoder encoder, @Value("${app.jwt.expiration-ms}") long expirationMillis) {
        if (expirationMillis < 60_000) throw new IllegalArgumentException("JWT expiration must be at least 60 seconds");
        this.encoder = encoder;
        this.expirationMillis = expirationMillis;
    }

    public AuthResponse issue(User user) {
        Instant now = Instant.now();
        Instant expiry = now.plusMillis(expirationMillis);
        var claims = JwtClaimsSet.builder().issuer(ISSUER).issuedAt(now).expiresAt(expiry)
                .subject(user.getId().toString()).claim("username", user.getUsername()).claim("scope", List.of("user")).build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new AuthResponse(token, "Bearer", expiry, toResponse(user));
    }

    public static UserResponse toResponse(User user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getEmail(), user.getFullname(),
                user.getPhoneNumber(), user.getAddress(), user.getCreatedAt());
    }
}
