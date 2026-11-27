package com.carecircle.dose;

import java.time.Instant;

/**
 * The few columns the generator needs to compare existing doses with the schedule
 * (a JPQL "constructor expression" fills it directly, without loading whole entities).
 * scheduleId is null if the schedule was deleted.
 */
public record PendingDose(Long id, Long scheduleId, Instant dueAt) {
}
