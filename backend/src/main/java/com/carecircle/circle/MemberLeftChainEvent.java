package com.carecircle.circle;

/**
 * Published when someone stops being able to log doses in a circle: they were removed, or
 * their role changed to VIEWER.
 *
 * <p>Other packages react without the circle package knowing about them: the medication
 * package un-assigns that person's schedules, and the dose package clears the cached timeline.
 * This keeps the dependency arrows pointing one way (medication and dose depend on circle,
 * never the reverse).
 */
public record MemberLeftChainEvent(Long circleId, Long userId) {
}
