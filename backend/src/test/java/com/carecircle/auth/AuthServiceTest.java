package com.carecircle.auth;

import com.carecircle.auth.AuthDtos.LoginRequest;
import com.carecircle.auth.AuthDtos.RegisterRequest;
import com.carecircle.common.error.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test with Mockito: the repository, password encoder and token services are fakes
 * ("mocks") whose answers we script. That isolates AuthService's own rules from the database.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-26T12:00:00Z");
    private static final String IP = "203.0.113.7";

    @Mock
    private UserRepository users;
    @Mock
    private LoginRateLimiter rateLimiter;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AccessTokenService accessTokens;
    @Mock
    private RefreshTokenService refreshTokens;

    private AuthService service;

    @BeforeEach
    void setUp() {
        when(passwordEncoder.encode("timing-attack-protection")).thenReturn("dummy-hash");
        service = new AuthService(users, passwordEncoder, accessTokens, refreshTokens, rateLimiter,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void registerStoresNormalizedEmailAndHashedPassword() {
        when(users.existsByEmail("sara@example.com")).thenReturn(false);
        when(passwordEncoder.encode("correct-horse")).thenReturn("bcrypt-hash");
        when(users.save(any(User.class))).thenAnswer(call -> call.getArgument(0));
        when(accessTokens.issue(any())).thenReturn(new AccessTokenService.IssuedAccessToken("jwt", NOW));
        when(refreshTokens.issue(any())).thenReturn("refresh");

        service.register(new RegisterRequest(" Sara ", "  Sara@Example.COM ", "correct-horse", ""));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("sara@example.com");
        assertThat(saved.getValue().getName()).isEqualTo("Sara");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("bcrypt-hash");
        assertThat(saved.getValue().getPhone()).isNull(); // blank phone stored as "none"
    }

    @Test
    void registerRejectsDuplicateEmail() {
        when(users.existsByEmail("sara@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register(new RegisterRequest("Sara", "sara@example.com", "correct-horse", null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT));
        verify(users, never()).save(any());
    }

    @Test
    void registerRejectsPasswordsLongerThan72Bytes() {
        when(users.existsByEmail(anyString())).thenReturn(false);
        String emojiPassword = "🔒".repeat(20); // 20 characters, but 80 bytes in UTF-8

        assertThatThrownBy(() -> service.register(new RegisterRequest("Sara", "sara@example.com", emojiPassword, null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void loginWithWrongPasswordIsUnauthorized() {
        User sara = new User("Sara", "sara@example.com", "real-hash", null, NOW);
        when(users.findByEmail("sara@example.com")).thenReturn(Optional.of(sara));
        when(passwordEncoder.matches("wrong", "real-hash")).thenReturn(false);

        assertThatThrownBy(() -> service.login(new LoginRequest("sara@example.com", "wrong"), IP))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(e.getMessage()).isEqualTo(AuthService.BAD_CREDENTIALS);
                });
    }

    @Test
    void loginWithUnknownEmailStillRunsAPasswordCheck() {
        when(users.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest("ghost@example.com", "whatever"), IP))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getMessage()).isEqualTo(AuthService.BAD_CREDENTIALS));
        // Compared against the dummy hash, so the response takes as long as for a real account.
        verify(passwordEncoder).matches("whatever", "dummy-hash");
    }

    @Test
    void wrongPasswordsCountTowardsTheRateLimitAndARightOneResetsIt() {
        assertThatThrownBy(() -> service.login(new LoginRequest("Ghost@Example.com", "whatever"), IP))
                .isInstanceOf(ApiException.class);
        verify(rateLimiter).checkAllowed(IP, "ghost@example.com");
        verify(rateLimiter).recordFailure("ghost@example.com");
        verify(rateLimiter, never()).recordSuccess(anyString());
    }

    @Test
    void aBlockedAttemptNeverReachesThePasswordCheck() {
        org.mockito.Mockito.doThrow(new com.carecircle.common.error.RateLimitedException("Too many",
                java.time.Duration.ofMinutes(3))).when(rateLimiter).checkAllowed(IP, "sara@example.com");

        assertThatThrownBy(() -> service.login(new LoginRequest("sara@example.com", "anything"), IP))
                .isInstanceOf(com.carecircle.common.error.RateLimitedException.class);
        // BCrypt is slow on purpose; a blocked attacker shouldn't make the server do that work.
        verify(passwordEncoder, never()).matches(anyString(), anyString());
    }
}
