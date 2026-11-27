package com.carecircle.medication;

/**
 * Published (inside the same transaction) whenever a medication or one of its schedules is
 * created, edited, stopped or deleted. The dose package listens and brings the generated
 * doses and the cached timeline up to date. See {@code dose.DoseSyncListener}.
 */
public record MedicationChangedEvent(Long circleId, Long medicationId) {
}
