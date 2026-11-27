package com.carecircle.dose;

import com.carecircle.circle.EscalationTiming;

import java.time.Duration;
import java.time.Instant;

/**
 * The status a caregiver sees on the timeline (spec section 3).
 *
 * <pre>
 *   ---- UPCOMING ----|---- DUE ----|---- LATE ----|---- MISSED ----
 *                  -30 min        due   1st alert      admin alert
 *                                       (+15 default)  (+60 default)
 * </pre>
 * LATE and MISSED follow the circle's escalation timing, so the timeline turns "late" exactly
 * when the first text goes out and "missed" when the admin is contacted.
 *
 * <p>Computed from the stored {@link DoseStatus}, the due time and "now", every time the
 * timeline is read. Storing it would need a job to flip rows every minute.
 */
public enum TimelineStatus {
    UPCOMING,
    DUE,
    LATE,
    MISSED,
    GIVEN,
    SKIPPED;

    /** A dose counts as due (and can be marked as given) from 30 minutes before its time. */
    static final Duration DUE_FROM = Duration.ofMinutes(30);

    public static TimelineStatus of(DoseStatus stored, Instant dueAt, Instant now, EscalationTiming timing) {
        return switch (stored) {
            case GIVEN -> GIVEN;
            case SKIPPED -> SKIPPED;
            case PENDING -> {
                if (isBeforeDueWindow(dueAt, now)) {
                    yield UPCOMING;
                } else if (now.isBefore(dueAt.plus(timing.lateAfter()))) {
                    yield DUE;
                } else if (now.isBefore(dueAt.plus(timing.missedAfter()))) {
                    yield LATE;
                } else {
                    yield MISSED;
                }
            }
        };
    }

    /** True until 30 minutes before the due time: too early to give the dose. */
    static boolean isBeforeDueWindow(Instant dueAt, Instant now) {
        return now.isBefore(dueAt.minus(DUE_FROM));
    }
}
