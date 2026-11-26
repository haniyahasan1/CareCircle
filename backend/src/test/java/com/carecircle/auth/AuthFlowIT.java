package com.carecircle.auth;

import com.carecircle.AbstractIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Register, log in, refresh and log out, end to end through HTTP. */
class AuthFlowIT extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void registeredUserCanCallProtectedEndpoints() throws Exception {
        TestUser sara = registerUser("Sara Malik");

        perform(get("/api/me"), sara)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(sara.id()))
                .andExpect(jsonPath("$.name").value("Sara Malik"))
                .andExpect(jsonPath("$.email").value(sara.email()))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void passwordsAreStoredAsBcryptHashes() throws Exception {
        TestUser sara = registerUser("Sara");

        String stored = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, sara.id());

        assertThat(stored).startsWith("$2").doesNotContain(PASSWORD);
    }

    @Test
    void emailMustBeUniqueIgnoringCase() throws Exception {
        TestUser sara = registerUser("Sara");

        perform(post("/api/auth/register"), null,
                Map.of("name", "Sara again", "email", sara.email().toUpperCase(), "password", PASSWORD))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("An account with this email already exists"));
    }

    @Test
    void invalidRegistrationReturnsFieldErrors() throws Exception {
        perform(post("/api/auth/register"), null,
                Map.of("name", "", "email", "not-an-email", "password", "short", "phone", "555-1234"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").value("must be between 8 and 72 characters"))
                .andExpect(jsonPath("$.errors.phone").value(containsString("international format")));
    }

    @Test
    void loginWithCorrectPasswordReturnsTokens() throws Exception {
        TestUser sara = registerUser("Sara");

        perform(post("/api/auth/login"), null, Map.of("email", sara.email(), "password", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.user.id").value(sara.id()));
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheSameAnswer() throws Exception {
        TestUser sara = registerUser("Sara");

        perform(post("/api/auth/login"), null, Map.of("email", sara.email(), "password", "wrong-password"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(AuthService.BAD_CREDENTIALS));
        perform(post("/api/auth/login"), null, Map.of("email", "nobody@example.com", "password", PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(AuthService.BAD_CREDENTIALS));
    }

    @Test
    void protectedEndpointsRejectMissingOrForgedTokens() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").header("Authorization", "Bearer not.a.real-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void accessTokenExpiresAfterFifteenMinutes() throws Exception {
        TestUser sara = registerUser("Sara");

        clock.advance(Duration.ofMinutes(14));
        perform(get("/api/me"), sara).andExpect(status().isOk());

        clock.advance(Duration.ofMinutes(2)); // 16 minutes after it was issued
        perform(get("/api/me"), sara).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshRotatesTheRefreshToken() throws Exception {
        TestUser sara = registerUser("Sara");

        JsonNode refreshed = json(perform(post("/api/auth/refresh"), null, Map.of("refreshToken", sara.refreshToken()))
                .andExpect(status().isOk()));
        String newRefreshToken = refreshed.get("refreshToken").asText();
        assertThat(newRefreshToken).isNotEqualTo(sara.refreshToken());

        // The old refresh token was used up...
        perform(post("/api/auth/refresh"), null, Map.of("refreshToken", sara.refreshToken()))
                .andExpect(status().isUnauthorized());
        // ...and the new one works.
        perform(post("/api/auth/refresh"), null, Map.of("refreshToken", newRefreshToken))
                .andExpect(status().isOk());
    }

    @Test
    void refreshTokenGivesANewWorkingAccessTokenAfterExpiry() throws Exception {
        TestUser sara = registerUser("Sara");
        clock.advance(Duration.ofHours(1)); // access token long expired, refresh token still valid

        JsonNode refreshed = json(perform(post("/api/auth/refresh"), null, Map.of("refreshToken", sara.refreshToken()))
                .andExpect(status().isOk()));

        mvc.perform(get("/api/me").header("Authorization", "Bearer " + refreshed.get("accessToken").asText()))
                .andExpect(status().isOk());
    }

    @Test
    void refreshTokenExpiresAfterFourteenDays() throws Exception {
        TestUser sara = registerUser("Sara");
        clock.advance(Duration.ofDays(14).plusMinutes(1));

        perform(post("/api/auth/refresh"), null, Map.of("refreshToken", sara.refreshToken()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesTheRefreshToken() throws Exception {
        TestUser sara = registerUser("Sara");

        perform(post("/api/auth/logout"), null, Map.of("refreshToken", sara.refreshToken()))
                .andExpect(status().isNoContent());

        perform(post("/api/auth/refresh"), null, Map.of("refreshToken", sara.refreshToken()))
                .andExpect(status().isUnauthorized());
    }
}
