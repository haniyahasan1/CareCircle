package com.carecircle.common.security;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Put this on a controller method parameter to receive the logged-in user's id:
 * <pre>
 * GET /api/circles
 * public List&lt;CircleSummary&gt; myCircles(@CurrentUserId Long userId) { ... }
 * </pre>
 *
 * <p>How it works: after Spring Security validates the JWT, the "principal" is a
 * {@code Jwt} object. Our tokens store the user id in the standard {@code sub} (subject) claim.
 * The expression below reads {@code jwt.getSubject()} and parses it to a Long.
 * Only use it on endpoints that require authentication.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@AuthenticationPrincipal(expression = "T(java.lang.Long).parseLong(subject)")
public @interface CurrentUserId {
}
