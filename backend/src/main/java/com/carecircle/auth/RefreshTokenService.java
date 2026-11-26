package com.carecircle.auth;

import com.carecircle.common.error.ApiException;
import com.carecircle.common.security.JwtProperties;
import com.carecircle.common.security.SecureTokens;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Issues, rotates and revokes refresh tokens.
 *
 * <p><b>Rotation:</b> every time a refresh token is used, it is revoked and a new one is
 * returned. A stolen refresh token therefore stops working as soon as the real user
 * refreshes, and each token can be used at most once.
 */
@Service
public class RefreshTokenService {

    private final RefreshTokenRepository repository;
    private final JwtProperties properties;
    private final Clock clock;

    public RefreshTokenService(RefreshTokenRepository repository, JwtProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /** Creates a new refresh token and returns the raw value (the only time it's ever visible). */
    @Transactional
    public String issue(User user) {
        Instant now = clock.instant();
        String rawToken = SecureTokens.generate();
        repository.save(new RefreshToken(user, SecureTokens.hash(rawToken), now.plus(properties.refreshTokenTtl()), now));
        return rawToken;
    }

    /**
     * Revokes the presented token and returns the user it belonged to, so the caller can
     * issue a fresh pair. {@code @Transactional}: the revoke and the caller's new token are
     * saved together, or not at all.
     */
    @Transactional
    public User consume(String rawToken) {
        Instant now = clock.instant();
        RefreshToken token = repository.findByTokenHash(SecureTokens.hash(rawToken))
                .filter(t -> t.isActive(now))
                .orElseThrow(() -> ApiException.unauthorized("Session expired. Please log in again."));
        token.revoke(now);
        // No repository.save() needed: the entity was loaded in this transaction, so Hibernate
        // tracks it and writes the change at commit ("dirty checking").
        return token.getUser();
    }

    /** Logout. Unknown or already-revoked tokens are ignored: the end result is the same. */
    @Transactional
    public void revoke(String rawToken) {
        repository.findByTokenHash(SecureTokens.hash(rawToken))
                .ifPresent(token -> token.revoke(clock.instant()));
    }
}
