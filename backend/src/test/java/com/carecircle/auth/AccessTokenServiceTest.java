package com.carecircle.auth;

import com.carecircle.common.security.JwtProperties;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit test: no Spring, no database. Plain objects created with `new`. */
class AccessTokenServiceTest {

    private static final String SECRET = Base64.getEncoder().encodeToString(new byte[32]);
    private static final Instant NOW = Instant.parse("2026-03-08T12:00:00Z");

    private final JwtProperties properties =
            new JwtProperties("carecircle", SECRET, Duration.ofMinutes(15), Duration.ofDays(14));
    private final AccessTokenService service = new AccessTokenService(
            new NimbusJwtEncoder(new ImmutableSecret<>(properties.signingKey())), properties,
            Clock.fixed(NOW, ZoneOffset.UTC));

    /**
     * Checks only the signature. NOW is a fixed date in the past, so the default expiry check
     * would reject every token; switching it off makes the tamper tests prove the signature
     * check specifically. (Expiry is tested end-to-end in AuthFlowIT.)
     */
    private final JwtDecoder decoder = signatureOnlyDecoder();

    private JwtDecoder signatureOnlyDecoder() {
        NimbusJwtDecoder nimbus = NimbusJwtDecoder.withSecretKey(properties.signingKey())
                .macAlgorithm(MacAlgorithm.HS256).build();
        nimbus.setJwtValidator(jwt -> OAuth2TokenValidatorResult.success());
        return nimbus;
    }

    @Test
    void tokenIdentifiesTheUserAndExpiresInFifteenMinutes() {
        AccessTokenService.IssuedAccessToken issued = service.issue(user(42L, "Sara"));

        Jwt jwt = decoder.decode(issued.token());

        assertThat(jwt.getSubject()).isEqualTo("42");
        assertThat(jwt.getClaimAsString("name")).isEqualTo("Sara");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("carecircle");
        assertThat(jwt.getIssuedAt()).isEqualTo(NOW);
        assertThat(jwt.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15))).isEqualTo(issued.expiresAt());
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = service.issue(user(42L, "Sara")).token();
        String[] parts = token.split("\\.");
        // Swap in a payload claiming to be user 1, keeping the original signature.
        String forgedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"1\",\"iss\":\"carecircle\"}".getBytes());
        String forged = parts[0] + "." + forgedPayload + "." + parts[2];

        assertThatThrownBy(() -> decoder.decode(forged)).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        byte[] otherKey = new byte[32];
        otherKey[0] = 1;
        JwtProperties otherProperties = new JwtProperties("carecircle",
                Base64.getEncoder().encodeToString(otherKey), Duration.ofMinutes(15), Duration.ofDays(14));
        String token = new AccessTokenService(new NimbusJwtEncoder(new ImmutableSecret<>(otherProperties.signingKey())),
                otherProperties, Clock.fixed(NOW, ZoneOffset.UTC)).issue(user(42L, "Sara")).token();

        assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void secretShorterThan32BytesIsRefusedAtStartup() {
        String shortSecret = Base64.getEncoder().encodeToString(new byte[16]);

        assertThatThrownBy(() -> new JwtProperties("carecircle", shortSecret, Duration.ofMinutes(15), Duration.ofDays(14)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static User user(long id, String name) {
        User user = new User(name, "sara@example.com", "hash", null, NOW);
        ReflectionTestUtils.setField(user, "id", id); // normally assigned by the database
        return user;
    }
}
