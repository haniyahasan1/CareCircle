package com.carecircle.auth;

import com.carecircle.common.security.JwtProperties;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

/**
 * Creates short-lived JWT access tokens.
 *
 * <p>A JWT is three base64 parts: header.payload.signature. The payload ("claims") says who
 * the user is and when the token expires. The signature is an HMAC of the first two parts
 * with our secret key, so if anyone edits the payload (e.g. changes the user id), the
 * signature no longer matches and the token is rejected.
 *
 * <p>The payload is readable by anyone, just not editable, so we put only the user id and
 * name in it, never anything sensitive.
 */
@Service
public class AccessTokenService {

    private final JwtEncoder encoder;
    private final JwtProperties properties;
    private final Clock clock;

    // Constructor injection: Spring sees this constructor and passes in the beans it needs.
    // Fields can be final, and tests can create the class with plain `new`.
    public AccessTokenService(JwtEncoder encoder, JwtProperties properties, Clock clock) {
        this.encoder = encoder;
        this.properties = properties;
        this.clock = clock;
    }

    public IssuedAccessToken issue(User user) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.accessTokenTtl());

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(user.getId().toString()) // read back by @CurrentUserId
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim("name", user.getName())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();

        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedAccessToken(token, expiresAt);
    }

    public record IssuedAccessToken(String token, Instant expiresAt) {
    }
}
