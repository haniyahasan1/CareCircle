package com.carecircle.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings under {@code carecircle.rate-limit.login}.
 *
 * @param maxFailuresPerEmail wrong passwords allowed for one email within emailWindow
 * @param maxAttemptsPerIp    login attempts (right or wrong) allowed from one IP within ipWindow
 */
@ConfigurationProperties("carecircle.rate-limit.login")
public record LoginRateLimitProperties(int maxFailuresPerEmail, Duration emailWindow, int maxAttemptsPerIp,
                                       Duration ipWindow) {
}
