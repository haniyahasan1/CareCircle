package com.carecircle.dose;

import com.carecircle.circle.EscalationTiming;
import com.carecircle.common.PersonRef;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

/** Response bodies for GET /api/circles/{id}/timeline. */
public final class TimelineDtos {

    private TimelineDtos() {
    }

    /**
     * One day of the care recipient's doses.
     *
     * @param date     the day, in the recipient's calendar
     * @param timezone the recipient's zone; every localTime below is in this zone
     */
    public record TimelineResponse(LocalDate date, String timezone, List<TimelineItem> items,
                                   List<TimelineNotes.TimelineNote> notes) {
    }

    /** What's cached in Redis for one day: facts only (no statuses). */
    record CachedDay(List<TimelineEntry> entries, List<TimelineNotes.TimelineNote> notes) {
    }

    /**
     * @param dueAt     the exact moment, in UTC (e.g. 2027-03-15T12:00:00Z)
     * @param localTime the same moment on the recipient's clock (08:00). Sent by the server
     *                  so every client shows the same time, whatever zone the viewer is in.
     * @param administeredBy who gave or skipped it (null while pending)
     * @param alerts         missed-dose alerts so far, oldest first
     */
    public record TimelineItem(Long doseId, Long medicationId, String medicationName, String dosage,
                               String instructions, Instant dueAt, LocalTime localTime, TimelineStatus status,
                               PersonRef assignedTo, PersonRef administeredBy, Instant administeredAt,
                               String skipReason, List<DoseAlerts.Alert> alerts) {

        static TimelineItem from(TimelineEntry entry, ZoneId zone, Instant now, EscalationTiming timing) {
            return new TimelineItem(entry.doseId(), entry.medicationId(), entry.medicationName(), entry.dosage(),
                    entry.instructions(), entry.dueAt(), LocalTime.ofInstant(entry.dueAt(), zone),
                    TimelineStatus.of(entry.storedStatus(), entry.dueAt(), now, timing),
                    entry.assignedTo(), entry.administeredBy(), entry.administeredAt(), entry.skipReason(),
                    entry.alerts() == null ? List.of() : entry.alerts());
        }
    }
}
