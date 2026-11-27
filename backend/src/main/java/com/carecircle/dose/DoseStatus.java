package com.carecircle.dose;

/**
 * What is stored about a dose: only facts that don't change by themselves.
 * PENDING means "nobody has given or skipped it yet". Whether a pending dose is upcoming, due,
 * late or missed depends on the time right now, so that's computed on read: see
 * {@link TimelineStatus}.
 */
public enum DoseStatus {
    PENDING,
    GIVEN,
    SKIPPED
}
