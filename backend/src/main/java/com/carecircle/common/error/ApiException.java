package com.carecircle.common.error;

import org.springframework.http.HttpStatus;

import java.util.Map;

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
    private final Map<String, Object> properties;

    public ApiException(HttpStatus status, String message) {
        this(status, message, Map.of());
    }

    /**
     * @param properties extra fields added to the JSON error body, e.g. who already gave a dose:
     *                   {@code {"detail": "Already given by Sara at 8:04 AM", "administeredBy": {...}}}
     */
    public ApiException(HttpStatus status, String message, Map<String, Object> properties) {
        super(message);
        this.status = status;
        this.properties = Map.copyOf(properties);
    }

    public HttpStatus status() {
        return status;
    }

    public Map<String, Object> properties() {
        return properties;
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

    /** 422: the request is well-formed but can't be done right now (e.g. a dose that isn't due yet). */
    public static ApiException unprocessable(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, message);
    }

    /** 410 Gone: the thing existed but is no longer usable (e.g. an expired invite). */
    public static ApiException gone(String message) {
        return new ApiException(HttpStatus.GONE, message);
    }
}
