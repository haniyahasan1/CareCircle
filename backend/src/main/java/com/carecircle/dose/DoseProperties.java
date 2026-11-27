package com.carecircle.dose;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings under {@code carecircle.doses} in application.yml.
 *
 * @param generationCron    when the nightly generation job runs (Spring cron, UTC). "-" disables it.
 * @param daysAhead         how many days after today to generate doses for
 * @param timelineCacheTtl  safety net: cached timelines expire after this even if never invalidated
 */
@ConfigurationProperties("carecircle.doses")
public record DoseProperties(String generationCron, int daysAhead, Duration timelineCacheTtl) {
}
