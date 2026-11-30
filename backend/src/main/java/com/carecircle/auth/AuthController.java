package com.carecircle.auth;

import com.carecircle.auth.AuthDtos.AuthResponse;
import com.carecircle.auth.AuthDtos.LoginRequest;
import com.carecircle.auth.AuthDtos.RefreshRequest;
import com.carecircle.auth.AuthDtos.RegisterRequest;
import com.carecircle.auth.AuthDtos.UserResponse;
import com.carecircle.common.security.CurrentUserId;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP endpoints for accounts. Controllers stay thin: read the request, call a service,
 * return the result. Business rules live in the services, which are easier to test.
 *
 * <p>{@code @Valid} runs the validation annotations on the request record before the method
 * body executes; failures become a 400 response (see ApiExceptionHandler).
 */
@RestController
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/api/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/api/auth/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        // The client's address. Behind the HTTPS proxy in production, Tomcat takes it from the
        // X-Forwarded-For header the proxy adds (server.forward-headers-strategy in application.yml).
        return authService.login(request, http.getRemoteAddr());
    }

    @PostMapping("/api/auth/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return authService.refresh(request.refreshToken());
    }

    @PostMapping("/api/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshRequest request) {
        authService.logout(request.refreshToken());
    }

    @GetMapping("/api/me")
    public UserResponse me(@CurrentUserId Long userId) {
        return authService.currentUser(userId);
    }
}
