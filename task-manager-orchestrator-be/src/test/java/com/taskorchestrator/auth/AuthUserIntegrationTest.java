package com.taskorchestrator.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.taskorchestrator.user.UserRepository;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthUserIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    UserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    void registrationNormalizesIdentityHashesPasswordAndNeverReturnsHash() throws Exception {
        String email = email();
        MvcResult result = mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload("  DevUser  ", "  " + email.toUpperCase(Locale.ROOT) + "  ")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("DevUser"))
                .andExpect(jsonPath("$.email").value(email))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain("password", "passwordHash", "password_hash");
        var saved = users.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(saved.getUsername()).isEqualTo("DevUser");
        assertThat(passwordEncoder.matches("Correct-Horse-42", saved.getPasswordHash())).isTrue();
        assertThat(saved.isActive()).isTrue();
    }

    @Test
    void registrationRejectsDuplicateEmailCaseInsensitively() throws Exception {
        String email = email();
        register("first-user", email);
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload("second-user", email.toUpperCase(Locale.ROOT))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
    }

        @Test
        void registrationRejectsDuplicateUsernameCaseInsensitively() throws Exception {
                register("Unique-User", email());
                mvc.perform(post("/api/v1/auth/register")
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(registerPayload("unique-user", email())))
                                .andExpect(status().isConflict())
                                .andExpect(jsonPath("$.code").value("USERNAME_TAKEN"));
        }

    @Test
    void registrationRejectsMalformedEmailAndShortPassword() throws Exception {
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload("invalid-user", "not-an-email")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_EMAIL"));

        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"short-password-user","email":"short@example.test","fullname":"Test","password":"short"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void loginAcceptsUsernameOrEmailAndProtectedProfileRequiresBearerToken() throws Exception {
        String email = email();
        register("login-user", email);

        mvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized());

        String tokenByUsername = login("login-user");
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + tokenByUsername))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));

        String tokenByEmail = login(email);
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + tokenByEmail))
                .andExpect(status().isOk());
    }

        @Test
        void malformedBearerTokenIsRejected() throws Exception {
                mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer not-a-jwt"))
                                .andExpect(status().isUnauthorized());
        }

    @Test
    void incorrectPasswordReturnsGenericUnauthorizedResponse() throws Exception {
        String email = email();
        register("wrong-password-user", email);
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload(email, "not-the-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void profileCanBeUpdatedWithoutExposingSensitiveFields() throws Exception {
        String email = email();
        register("profile-user", email);
        String token = login(email);

        MvcResult result = mvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullname":"New Full Name","phoneNumber":"+84901234567","address":"HCMC"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullname").value("New Full Name"))
                .andExpect(jsonPath("$.phoneNumber").value("+84901234567"))
                .andReturn();

        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(response.has("passwordHash")).isFalse();
        assertThat(response.has("password_hash")).isFalse();
        assertThat(response.has("isActive")).isFalse();
    }

    @Test
    void passwordCanBeChangedAndOldPasswordStopsWorking() throws Exception {
        String email = email();
        register("password-change-user", email);
        String token = login(email);

        mvc.perform(post("/api/v1/users/me/change-password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"Correct-Horse-42","newPassword":"New-Secure-Pass-77"}
                                """))
                .andExpect(status().isNoContent());

        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload(email, "Correct-Horse-42")))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload(email, "New-Secure-Pass-77")))
                .andExpect(status().isOk());
    }

    @Test
    void deactivatedUserCannotLoginOrReusePreviouslyIssuedToken() throws Exception {
        String email = email();
        register("deactivate-user", email);
        String token = login(email);

        mvc.perform(delete("/api/v1/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        var saved = users.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(saved.isActive()).isFalse();
        assertThat(saved.getDeactivatedAt()).isNotNull();

        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload(email, "Correct-Horse-42")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutIsStatelessAndReturnsNoContent() throws Exception {
        String email = email();
        register("logout-user", email);
        String token = login(email);
        mvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        // Stateless JWT logout is client-side; the caller discards the token.
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private void register(String username, String email) throws Exception {
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload(username, email)))
                .andExpect(status().isCreated());
    }

    private String login(String identifier) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload(identifier, "Correct-Horse-42")))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String registerPayload(String username, String email) {
        return """
                {"username":%s,"email":%s,"fullname":"Test Person","password":"Correct-Horse-42"}
                """.formatted(quote(username), quote(email));
    }

    private String loginPayload(String identifier, String password) {
        return """
                {"identifier":%s,"password":%s}
                """.formatted(quote(identifier), quote(password));
    }

    private static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static String email() {
        return "user-" + UUID.randomUUID() + "@example.test";
    }
}
