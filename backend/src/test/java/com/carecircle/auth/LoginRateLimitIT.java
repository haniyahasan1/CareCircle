package com.carecircle.auth;

import com.carecircle.AbstractIntegrationTest;
import com.carecircle.common.error.RateLimitedException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Login rate limiting, against the real Redis. */
class LoginRateLimitIT extends AbstractIntegrationTest {

    @Autowired
    StringRedisTemplate redis;

    private org.springframework.test.web.servlet.ResultActions login(String email, String password) throws Exception {
        return perform(post("/api/auth/login"), null, Map.of("email", email, "password", password));
    }

    @Test
    void fiveWrongPasswordsLockTheAccountForAWhile() throws Exception {
        TestUser sara = registerUser("Sara");
        for (int i = 0; i < 5; i++) {
            login(sara.email(), "wrong-password").andExpect(status().isUnauthorized());
        }

        // Even the right password is refused now: the guesser can't tell when they got it.
        login(sara.email(), PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.detail", startsWith("Too many incorrect passwords for this account.")))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("15 minutes")));
    }

    @Test
    void theLockIsPerAccount() throws Exception {
        TestUser sara = registerUser("Sara");
        TestUser omar = registerUser("Omar");
        for (int i = 0; i < 5; i++) {
            login(sara.email(), "wrong-password");
        }

        login(omar.email(), PASSWORD).andExpect(status().isOk());
    }

    @Test
    void aSuccessfulLoginResetsTheCount() throws Exception {
        TestUser sara = registerUser("Sara");
        for (int i = 0; i < 4; i++) {
            login(sara.email(), "wrong-password");
        }
        login(sara.email(), PASSWORD).andExpect(status().isOk());

        for (int i = 0; i < 4; i++) {
            login(sara.email(), "wrong-password").andExpect(status().isUnauthorized());
        }
        login(sara.email(), PASSWORD).andExpect(status().isOk());
    }

    @Test
    void unknownEmailsAreLimitedTooSoTheLimitRevealsNothing() throws Exception {
        String ghost = "ghost+" + UUID.randomUUID() + "@example.com";
        for (int i = 0; i < 5; i++) {
            login(ghost, "guess").andExpect(status().isUnauthorized());
        }
        login(ghost, "guess").andExpect(status().isTooManyRequests());
    }

    /**
     * The per-IP limit, with a limiter set to 3 attempts a minute (the shared test setup raises
     * the real limit, because every test request comes from 127.0.0.1).
     */
    @Test
    void oneIpAddressIsLimitedAcrossAccounts() {
        LoginRateLimiter limiter = new LoginRateLimiter(redis,
                new LoginRateLimitProperties(5, Duration.ofMinutes(15), 3, Duration.ofMinutes(1)));
        String ip = "203.0.113." + (int) (Math.random() * 250);
        redis.delete("ratelimit:login:ip:" + ip);

        for (int i = 0; i < 3; i++) {
            limiter.checkAllowed(ip, "person" + i + "@example.com");
        }
        assertThatThrownBy(() -> limiter.checkAllowed(ip, "someone-else@example.com"))
                .isInstanceOf(RateLimitedException.class)
                .hasMessageStartingWith("Too many login attempts from your network.");

        // The counter always expires (set atomically with the first INCR by the Lua script).
        Long ttl = redis.getExpire("ratelimit:login:ip:" + ip);
        assertThat(ttl).isBetween(1L, 60L);
    }
}
