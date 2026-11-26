package com.carecircle.common.error;

import org.springframework.http.HttpStatus;

/**
 * An error we expect and want to show to the client with a specific HTTP status,
 * e.g. "email already registered" (409) or "invite expired" (410).
 *
 * <p>Services throw it; {@link ApiExceptionHandler} turns it into a JSON response.
 * Use the static factories so call sites read naturally:
 * {@code throw ApiException.conflict("Email is already registered")}.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    public static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, message);
    }

    public static ApiException unauthorized(String message) {
        return new ApiException(HttpStatus.UNAUTHORIZED, message);
    }

    public static ApiException notFound(String message) {
        return new ApiException(HttpStatus.NOT_FOUND, message);
    }

    public static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, message);
    }

    /** 410 Gone: the thing existed but is no longer usable (e.g. an expired invite). */
    public static ApiException gone(String message) {
        return new ApiException(HttpStatus.GONE, message);
    }
}
