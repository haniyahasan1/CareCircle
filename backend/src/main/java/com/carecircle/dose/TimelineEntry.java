package com.carecircle.dose;

import com.carecircle.common.PersonRef;

import java.time.Instant;
import java.util.List;

/**
 * The cached form of one timeline dose: only facts that don't change with the clock.
 * {@link TimelineService} turns it into a {@link TimelineDtos.TimelineItem} with the current status.
 */
public record TimelineEntry(Long doseId, Long medicationId, String medicationName, String dosage,
                            String instructions, Instant dueAt, DoseStatus storedStatus,
                            PersonRef assignedTo, PersonRef administeredBy, Instant administeredAt,
                            String skipReason, List<DoseAlerts.Alert> alerts) {

    static TimelineEntry from(ScheduledDose dose, List<DoseAlerts.Alert> alerts) {
        var medication = dose.getMedication();
        var schedule = dose.getSchedule();
        return new TimelineEntry(dose.getId(), medication.getId(), medication.getName(), medication.getDosage(),
                medication.getInstructions(), dose.getDueAt(), dose.getStatus(),
                schedule == null ? null : PersonRef.of(schedule.getAssignedUser()),
                PersonRef.of(dose.getAdministeredBy()), dose.getAdministeredAt(), dose.getSkipReason(), alerts);
    }
}
