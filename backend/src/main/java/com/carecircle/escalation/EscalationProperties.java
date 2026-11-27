package com.carecircle.escalation;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings under {@code carecircle.escalation}.
 *
 * @param scanIntervalMs how often to look for doses that just became due
 * @param startWindow    only start alerts for doses that became due within this long ago
 *                       (after downtime, don't text about doses from hours ago)
 * @param maxWaitHop     the longest a step message waits in RabbitMQ before checking the clock
 *                       again; alerts can be this much late at most
 * @param expireAfter    a step that runs this long after its time is recorded as EXPIRED, not sent
 */
@ConfigurationProperties("carecircle.escalation")
public record EscalationProperties(long scanIntervalMs, Duration startWindow, Duration maxWaitHop,
                                   Duration expireAfter) {
}
