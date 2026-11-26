package com.carecircle.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.Duration;
import java.util.Base64;

/**
 * Settings under {@code carecircle.jwt} in application.yml, bound into a typed record.
 * Spring converts "15m" and "14d" into {@link Duration}s for us.
 */
@ConfigurationProperties(prefix = "carecircle.jwt")
public record JwtProperties(String issuer, String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {

    public JwtProperties {
        if (Base64.getDecoder().decode(secret).length < 32) {
            // HMAC-SHA256 needs a key of at least 256 bits to be secure.
            throw new IllegalArgumentException("carecircle.jwt.secret must be at least 32 bytes (base64)");
        }
    }

    /** The HMAC key used both to sign new tokens and to verify incoming ones. */
    public SecretKey signingKey() {
        return new SecretKeySpec(Base64.getDecoder().decode(secret), "HmacSHA256");
    }
}
