package com.carecircle.dose;

import com.carecircle.circle.EscalationTiming;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class TimelineStatusTest {

    private static final Instant DUE = Instant.parse("2027-01-04T13:00:00Z");
    private static final EscalationTiming DEFAULT_TIMING = new EscalationTiming(15, 30, 60);

    /** Minutes relative to the due time, and the status a pending dose has at that moment. */
    @ParameterizedTest(name = "{0} min -> {1}")
    @CsvSource({
            "-120, UPCOMING",
            "-31,  UPCOMING",
            "-30,  DUE",       // the "due" window opens 30 minutes early
            "0,    DUE",
            "14,   DUE",
            "15,   LATE",      // first alert (default timing)
            "59,   LATE",
            "60,   MISSED",    // admin alert (default timing)
            "600,  MISSED",
    })
    void pendingDoseStatusDependsOnTheTime(long minutesFromDue, TimelineStatus expected) {
        Instant now = DUE.plus(Duration.ofMinutes(minutesFromDue));

        assertThat(TimelineStatus.of(DoseStatus.PENDING, DUE, now, DEFAULT_TIMING)).isEqualTo(expected);
    }

    @ParameterizedTest
    @EnumSource(value = DoseStatus.class, names = {"GIVEN", "SKIPPED"})
    void givenAndSkippedDosesKeepTheirStatusForever(DoseStatus stored) {
        Instant muchLater = DUE.plus(Duration.ofDays(3));

        assertThat(TimelineStatus.of(stored, DUE, muchLater, DEFAULT_TIMING).name()).isEqualTo(stored.name());
    }

    @Test
    void lateAndMissedFollowTheCirclesAlertTiming() {
        EscalationTiming relaxed = new EscalationTiming(30, 60, 120);

        assertThat(TimelineStatus.of(DoseStatus.PENDING, DUE, DUE.plus(Duration.ofMinutes(20)), relaxed))
                .isEqualTo(TimelineStatus.DUE);
        assertThat(TimelineStatus.of(DoseStatus.PENDING, DUE, DUE.plus(Duration.ofMinutes(90)), relaxed))
                .isEqualTo(TimelineStatus.LATE);
        assertThat(TimelineStatus.of(DoseStatus.PENDING, DUE, DUE.plus(Duration.ofMinutes(120)), relaxed))
                .isEqualTo(TimelineStatus.MISSED);
    }
}
