package com.carecircle.auth;

import com.carecircle.auth.AuthDtos.AuthResponse;
import com.carecircle.auth.AuthDtos.LoginRequest;
import com.carecircle.auth.AuthDtos.RegisterRequest;
import com.carecircle.auth.AuthDtos.UserResponse;
import com.carecircle.common.error.ApiException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;

/** Registration, login, token refresh and logout. */
@Service
public class AuthService {

    /** Same message for "no such email" and "wrong password", so attackers can't probe for accounts. */
    static final String BAD_CREDENTIALS = "Incorrect email or password";

    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository users;
    private final LoginRateLimiter rateLimiter;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenService accessTokens;
    private final RefreshTokenService refreshTokens;
    private final Clock clock;

    /**
     * A real BCrypt hash of a throwaway password. When someone logs in with an unknown email
     * we still compare against this, so the response takes as long as a real wrong-password
     * check. Otherwise a fast reply would reveal "this email has no account" (a timing attack).
     */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, AccessTokenService accessTokens,
                       RefreshTokenService refreshTokens, LoginRateLimiter rateLimiter, Clock clock) {
        this.users = users;
        this.rateLimiter = rateLimiter;
        this.passwordEncoder = passwordEncoder;
        this.accessTokens = accessTokens;
        this.refreshTokens = refreshTokens;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("timing-attack-protection");
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = User.normalizeEmail(request.email());
        if (users.existsByEmail(email)) {
            throw ApiException.conflict("An account with this email already exists");
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw ApiException.badRequest("Password is too long");
        }

        String phone = request.phone() == null || request.phone().isBlank() ? null : request.phone();
        User user = users.save(new User(request.name().trim(), email, passwordEncoder.encode(request.password()),
                phone, clock.instant()));
        return issueTokens(user);
    }

    @Transactional
    /** @param clientIp the caller's IP address, for rate limiting */
    public AuthResponse login(LoginRequest request, String clientIp) {
        String email = User.normalizeEmail(request.email());
        // Before the (deliberately slow) BCrypt check, so blocked attempts cost almost nothing.
        rateLimiter.checkAllowed(clientIp, email);
        User user = users.findByEmail(email).orElse(null);
        String hashToCheck = user != null ? user.getPasswordHash() : dummyHash;

        boolean passwordMatches = passwordEncoder.matches(request.password(), hashToCheck);
        if (user == null || !passwordMatches) {
            // Counted for unknown emails too, so the limit doesn't reveal which accounts exist.
            rateLimiter.recordFailure(email);
            throw ApiException.unauthorized(BAD_CREDENTIALS);
        }
        rateLimiter.recordSuccess(email);
        return issueTokens(user);
    }

    /** Exchanges a refresh token for a new access token AND a new refresh token (rotation). */
    @Transactional
    public AuthResponse refresh(String refreshToken) {
        User user = refreshTokens.consume(refreshToken);
        return issueTokens(user);
    }

    public void logout(String refreshToken) {
        refreshTokens.revoke(refreshToken);
    }

    @Transactional(readOnly = true)
    public UserResponse currentUser(Long userId) {
        return users.findById(userId)
                .map(UserResponse::from)
                .orElseThrow(() -> ApiException.unauthorized("Account no longer exists"));
    }

    private AuthResponse issueTokens(User user) {
        AccessTokenService.IssuedAccessToken access = accessTokens.issue(user);
        String refresh = refreshTokens.issue(user);
        return new AuthResponse(access.token(), access.expiresAt(), refresh, UserResponse.from(user));
    }
}
