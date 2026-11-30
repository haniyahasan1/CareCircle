package com.carecircle.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Makes Spring Security's own 401 and 403 answers use the same JSON "problem details" shape as
 * every other error. Without this, a missing or expired token got an empty 401 body, unlike the
 * rest of the API.
 *
 * <p>These run in the security filters, before any controller, so the normal
 * {@code @RestControllerAdvice} can't handle them.
 */
@Component
public class ProblemJsonSecurityHandlers {

    private final ObjectMapper objectMapper;

    public ProblemJsonSecurityHandlers(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** No token, a bad token, or an expired one. */
    public AuthenticationEntryPoint unauthorized() {
        return (request, response, ex) -> {
            // Standard hint for clients: this API expects a Bearer token.
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            write(response, HttpStatus.UNAUTHORIZED, "Please log in to continue.");
        };
    }

    public AccessDeniedHandler forbidden() {
        return (request, response, ex) -> write(response, HttpStatus.FORBIDDEN, "You don't have permission to do that.");
    }

    private void write(HttpServletResponse response, HttpStatus status, String detail) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), ProblemDetail.forStatusAndDetail(status, detail));
    }
}
