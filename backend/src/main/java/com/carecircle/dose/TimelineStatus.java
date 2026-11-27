package com.carecircle.dose;

import java.time.Duration;
import java.time.Instant;

/**
 * The status a caregiver sees on the timeline (spec section 3).
 *
 * <pre>
 *   ---- UPCOMING ----|---- DUE ----|---- LATE ----|---- MISSED ----
 *                  -30 min       due +15 min       +60 min
 * </pre>
 * The +15 and +60 boundaries match the escalation chain in milestone 6: the first text goes
 * out when a dose becomes late, and the admin is contacted when it's missed.
 *
 * <p>Computed from the stored {@link DoseStatus}, the due time and "now", every time the
 * timeline is read. Storing it would need a job to flip thousands of rows every minute.
 */
public enum TimelineStatus {
    UPCOMING,
    DUE,
    LATE,
    MISSED,
    GIVEN,
    SKIPPED;

    static final Duration DUE_FROM = Duration.ofMinutes(30);    // before the due time
    static final Duration LATE_AFTER = Duration.ofMinutes(15);  // after the due time
    static final Duration MISSED_AFTER = Duration.ofMinutes(60);

    public static TimelineStatus of(DoseStatus stored, Instant dueAt, Instant now) {
        return switch (stored) {
            case GIVEN -> GIVEN;
            case SKIPPED -> SKIPPED;
            case PENDING -> {
                if (now.isBefore(dueAt.minus(DUE_FROM))) {
                    yield UPCOMING;
                } else if (now.isBefore(dueAt.plus(LATE_AFTER))) {
                    yield DUE;
                } else if (now.isBefore(dueAt.plus(MISSED_AFTER))) {
                    yield LATE;
                } else {
                    yield MISSED;
                }
            }
        };
    }
}
