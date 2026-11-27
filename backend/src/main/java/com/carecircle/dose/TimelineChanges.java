package com.carecircle.dose;

import com.carecircle.common.PersonRef;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * The one call every timeline change makes. It publishes a {@link TimelineChangedEvent}, and
 * the listeners take care of the rest after the commit, in this order:
 * <ol>
 *   <li>clear the cached timeline ({@link TimelineCacheInvalidator}),</li>
 *   <li>tell open browsers to re-fetch (notification.LiveUpdatePublisher).</li>
 * </ol>
 * The order matters: if browsers were told first, they could re-fetch the old cached timeline.
 */
@Component
public class TimelineChanges {

    private final ApplicationEventPublisher events;
    private final Clock clock;

    public TimelineChanges(ApplicationEventPublisher events, Clock clock) {
        this.events = events;
        this.clock = clock;
    }

    /** Doses were added, removed or re-assigned (schedule edits, nightly generation, ...). */
    public void timelineChanged(Long circleId) {
        events.publishEvent(new TimelineChangedEvent(circleId, TimelineChangedEvent.Type.TIMELINE_CHANGED,
                null, null, null, clock.instant()));
    }

    public void noteAdded(Long circleId, PersonRef author) {
        events.publishEvent(new TimelineChangedEvent(circleId, TimelineChangedEvent.Type.NOTE_ADDED,
                null, null, author, clock.instant()));
    }

    void doseGiven(Long circleId, Long doseId, String medicationName, PersonRef actor) {
        events.publishEvent(new TimelineChangedEvent(circleId, TimelineChangedEvent.Type.DOSE_GIVEN,
                doseId, medicationName, actor, clock.instant()));
    }

    void doseSkipped(Long circleId, Long doseId, String medicationName, PersonRef actor) {
        events.publishEvent(new TimelineChangedEvent(circleId, TimelineChangedEvent.Type.DOSE_SKIPPED,
                doseId, medicationName, actor, clock.instant()));
    }
}
