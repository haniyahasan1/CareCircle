package com.carecircle.dose;

import com.carecircle.common.PersonRef;

import java.time.Instant;

/**
 * "Something on this circle's timeline changed." Published inside the transaction that made
 * the change; listeners act only once it has committed (see TimelineCacheInvalidator and
 * notification.LiveUpdatePublisher).
 *
 * <p>This record is also exactly what browsers receive over the WebSocket. It's a nudge, not
 * the data: clients re-fetch the timeline from the REST API, which stays the one source of
 * truth and applies the usual permission checks.
 *
 * @param doseId         set for DOSE_GIVEN / DOSE_SKIPPED
 * @param medicationName set for DOSE_GIVEN / DOSE_SKIPPED, so the UI can say what happened
 * @param actor          who did it; null for system changes (e.g. the nightly job)
 */
public record TimelineChangedEvent(Long circleId, Type type, Long doseId, String medicationName,
                                   PersonRef actor, Instant occurredAt) {

    public enum Type {
        DOSE_GIVEN,
        DOSE_SKIPPED,
        /** Someone wrote a handoff note (actor is the author). */
        NOTE_ADDED,
        /** Medications, schedules or assignments changed: re-fetch, nothing to announce. */
        TIMELINE_CHANGED
    }
}
