package com.taskmanager.orchestrator.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("postgres-test")
class AuthIntegrationTest {
    @Autowired MockMvc mvc;
    @Test void registrationLoginAndProtectedProfileUseJwt() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\" Alice \",\"email\":\"ALICE@example.com\",\"fullname\":\"Alice\",\"password\":\"a-very-safe-password\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        MvcResult login=mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"ALICE@EXAMPLE.COM\",\"password\":\"a-very-safe-password\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty()).andReturn();
        String token=com.jayway.jsonpath.JsonPath.read(login.getResponse().getContentAsString(),"$.accessToken");
        mvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users/me").header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("alice@example.com"));
    }

    @Test void duplicateIdentityAndInvalidPasswordAreRejected() throws Exception {
        String body="{\"username\":\"bob\",\"email\":\"bob@example.com\",\"fullname\":\"Bob\",\"password\":\"strong-password\"}";
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"BOB\",\"email\":\"other@example.com\",\"fullname\":\"Bob\",\"password\":\"strong-password\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"x\",\"email\":\"not-an-email\",\"fullname\":\"X\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test void passwordChangeAndSoftDeletionInvalidateOldCredentials() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"carol\",\"email\":\"carol@example.com\",\"fullname\":\"Carol\",\"password\":\"old-password-123\"}"));
        MvcResult login=mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"carol\",\"password\":\"old-password-123\"}")).andReturn();
        String token=com.jayway.jsonpath.JsonPath.read(login.getResponse().getContentAsString(),"$.accessToken");
        mvc.perform(post("/api/v1/users/me/change-password").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"old-password-123\",\"newPassword\":\"new-password-456\"}")).andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"carol\",\"password\":\"old-password-123\"}")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/users/me").header("Authorization","Bearer "+token)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/users/me").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
    }
}
