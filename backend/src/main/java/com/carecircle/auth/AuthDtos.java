package com.carecircle.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * Request and response bodies for the auth endpoints.
 *
 * <p>DTOs ("data transfer objects") are separate from the {@link User} entity on purpose:
 * the API never accidentally exposes passwordHash, and the database can change without
 * breaking the API. Java records give us immutable classes with equals/hashCode/toString,
 * and Jackson converts them to and from JSON.
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 255) String email,
            // BCrypt only looks at the first 72 bytes of a password; AuthService also checks bytes.
            @NotBlank @Size(min = 8, max = 72, message = "must be between 8 and 72 characters") String password,
            // Optional. International format so SMS works later: +14165550123
            @Pattern(regexp = "^\\+[1-9]\\d{7,14}$", message = "must be in international format, e.g. +14165550123")
            String phone) {
    }

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {
    }

    public record RefreshRequest(@NotBlank String refreshToken) {
    }

    public record UserResponse(Long id, String name, String email, String phone) {

        static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getName(), user.getEmail(), user.getPhone());
        }
    }

    /** Returned by register, login and refresh. */
    public record AuthResponse(String accessToken, Instant accessTokenExpiresAt, String refreshToken, UserResponse user) {
    }
}
