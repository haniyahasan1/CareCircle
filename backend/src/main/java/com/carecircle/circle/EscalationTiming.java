package com.carecircle.circle;

import java.time.Duration;

/**
 * When the missed-dose alerts go out, in minutes after a dose's due time.
 * Defaults: assigned caregiver at +15, the next person at +30, an admin at +60.
 *
 * <p>The same numbers drive the timeline: a pending dose is LATE from the first alert and
 * MISSED from the admin alert.
 */
public record EscalationTiming(int firstAlertMinutes, int secondAlertMinutes, int adminAlertMinutes) {

    public static final int MAX_MINUTES = 240;

    /** Each alert strictly after the previous one, all within 4 hours. */
    public boolean isValid() {
        return 0 < firstAlertMinutes && firstAlertMinutes < secondAlertMinutes
                && secondAlertMinutes < adminAlertMinutes && adminAlertMinutes <= MAX_MINUTES;
    }

    /** Delay of escalation step 1, 2 or 3 after the due time. */
    public Duration delayOfStep(int step) {
        return Duration.ofMinutes(switch (step) {
            case 1 -> firstAlertMinutes;
            case 2 -> secondAlertMinutes;
            case 3 -> adminAlertMinutes;
            default -> throw new IllegalArgumentException("Escalation steps are 1 to 3, not " + step);
        });
    }

    public Duration lateAfter() {
        return Duration.ofMinutes(firstAlertMinutes);
    }

    public Duration missedAfter() {
        return Duration.ofMinutes(adminAlertMinutes);
    }
}
