package com.carecircle.common.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import java.time.Clock;
import java.time.Duration;

/**
 * Who may call which URLs, and how requests are authenticated.
 *
 * <p>Every request passes through Spring Security's filter chain before reaching a controller.
 * For requests with an {@code Authorization: Bearer <jwt>} header, the resource-server filter
 * checks the token's signature, expiry and issuer. If valid, the request is "authenticated"
 * as that user; if missing or invalid on a protected URL, the response is 401.
 *
 * <p>This class decides <em>authentication</em> (who are you?). <em>Authorization</em> inside a
 * circle (are you an ADMIN of circle 7?) depends on data, so it lives in
 * {@code CircleAccess}, called from the services.
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ProblemJsonSecurityHandlers problems) throws Exception {
        http
                // CSRF attacks rely on the browser sending cookies automatically. We authenticate
                // with a header the browser never adds on its own, so CSRF protection isn't needed.
                .csrf(csrf -> csrf.disable())
                // No server-side sessions: every request carries its own token ("stateless").
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/auth/register", "/api/auth/login",
                                "/api/auth/refresh", "/api/auth/logout").permitAll()
                        // Preview an invite before logging in ("Sara invited you to join...")
                        .requestMatchers(HttpMethod.GET, "/api/invites/*").permitAll()
                        // The WebSocket handshake. Browsers can't send our Authorization header
                        // here, so the token is checked in the STOMP CONNECT frame instead
                        // (notification/StompAuthInterceptor).
                        .requestMatchers("/ws").permitAll()
                        // API documentation (springdoc): the OpenAPI JSON and Swagger UI
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**")
                        .permitAll()
                        // Demo login details, shown on the login page when the demo is enabled
                        .requestMatchers(HttpMethod.GET, "/api/demo").permitAll()
                        // Spring forwards errors to /error; without this, error responses for
                        // anonymous calls would be hidden behind a 401.
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated())
                // Same JSON error shape as the rest of the API for 401 and 403.
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(problems.unauthorized())
                        .accessDeniedHandler(problems.forbidden()))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(Customizer.withDefaults())
                        .authenticationEntryPoint(problems.unauthorized()));
        return http.build();
    }

    /** BCrypt: slow, salted password hashing. Strength 10 = 2^10 rounds (~50-100 ms per hash). */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** Signs new access tokens with HMAC-SHA256 using our secret key. */
    @Bean
    JwtEncoder jwtEncoder(JwtProperties properties) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(properties.signingKey()));
    }

    /**
     * Verifies incoming access tokens: correct signature, issued by us, not expired.
     * The expiry check uses our injectable Clock so tests can fast-forward time.
     */
    @Bean
    JwtDecoder jwtDecoder(JwtProperties properties, Clock clock) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(properties.signingKey())
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        JwtTimestampValidator expiry = new JwtTimestampValidator(Duration.ofSeconds(30)); // small clock skew allowance
        expiry.setClock(clock);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                expiry, new JwtIssuerValidator(properties.issuer())));
        return decoder;
    }
}
