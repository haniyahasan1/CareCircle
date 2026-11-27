package com.carecircle.dose;

import com.carecircle.common.PersonRef;

import java.time.Instant;
import java.util.List;

/**
 * Handoff notes for the timeline. Defined here, implemented by the note package
 * (NoteService), so dose never depends on note. Same pattern as {@link DoseAlerts}.
 */
public interface TimelineNotes {

    record TimelineNote(Long id, PersonRef author, String body, Instant createdAt) {
    }

    /** The circle's notes written in [from, to), oldest first. */
    List<TimelineNote> between(Long circleId, Instant from, Instant to);
}
