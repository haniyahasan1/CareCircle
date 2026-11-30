package com.carecircle.common.config;

import com.carecircle.common.security.JwtProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Refuses to start in production with the development JWT secret from application.yml.
 * Anyone could read that secret in the repository and sign their own tokens ("I am user 1").
 * Failing loudly at startup is better than running insecurely.
 */
@Configuration
@Profile("prod")
class ProductionSafetyCheck {

    /** The first characters of the dev default; enough to recognise it. */
    static final String DEV_SECRET_PREFIX = "uMVuITNk5LILu7BH";

    ProductionSafetyCheck(JwtProperties jwt) {
        if (jwt.secret().startsWith(DEV_SECRET_PREFIX)) {
            throw new IllegalStateException(
                    "JWT_SECRET is not set: refusing to start in production with the development secret. "
                            + "Generate one with: openssl rand -base64 48");
        }
    }
}
