package com.carecircle.circle;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** Settings under {@code carecircle.invites} in application.yml. */
@ConfigurationProperties(prefix = "carecircle.invites")
public record InviteProperties(Duration ttl, String frontendBaseUrl) {
}
