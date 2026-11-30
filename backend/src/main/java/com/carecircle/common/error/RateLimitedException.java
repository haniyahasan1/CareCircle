package com.carecircle.common.error;

import org.springframework.http.HttpStatus;

import java.time.Duration;

/** 429 Too Many Requests. The handler adds a Retry-After header (in seconds). */
public class RateLimitedException extends ApiException {

    private final Duration retryAfter;

    public RateLimitedException(String message, Duration retryAfter) {
        super(HttpStatus.TOO_MANY_REQUESTS, message);
        this.retryAfter = retryAfter;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
