package com.carecircle.common.config;

import com.carecircle.common.security.JwtProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductionSafetyCheckTest {

    private static JwtProperties jwtWithSecret(String secret) {
        return new JwtProperties("carecircle", secret, Duration.ofMinutes(15), Duration.ofDays(14));
    }

    @Test
    void refusesTheDevelopmentSecret() {
        String devSecret = "uMVuITNk5LILu7BHhtW28hoR0hpv5VrWTrvFPfX80m77E4O9+jo7KsYZ1f/D97qm";

        assertThatThrownBy(() -> new ProductionSafetyCheck(jwtWithSecret(devSecret)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void acceptsARealSecret() {
        String secret = Base64.getEncoder().encodeToString(new byte[48]);

        assertThatCode(() -> new ProductionSafetyCheck(jwtWithSecret(secret))).doesNotThrowAnyException();
    }
}
