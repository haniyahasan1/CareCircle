package com.carecircle.note;

import com.carecircle.audit.AuditAction;
import com.carecircle.audit.AuditLog;
import com.carecircle.circle.CircleAccess;
import com.carecircle.circle.CirclePermission;
import com.carecircle.circle.Membership;
import com.carecircle.common.PersonRef;
import com.carecircle.dose.TimelineChanges;
import com.carecircle.dose.TimelineNotes;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Writing handoff notes, and reading them for the timeline (it implements the dose package's
 * {@link TimelineNotes}).
 */
@Service
class NoteService implements TimelineNotes {

    private final NoteRepository notes;
    private final CircleAccess access;
    private final AuditLog auditLog;
    private final TimelineChanges timelineChanges;
    private final Clock clock;

    NoteService(NoteRepository notes, CircleAccess access, AuditLog auditLog, TimelineChanges timelineChanges,
                Clock clock) {
        this.notes = notes;
        this.access = access;
        this.auditLog = auditLog;
        this.timelineChanges = timelineChanges;
        this.clock = clock;
    }

    @Transactional
    public TimelineNote add(Long userId, Long circleId, String body) {
        Membership author = access.require(userId, circleId, CirclePermission.WRITE_NOTES);
        Note note = notes.save(new Note(circleId, author.getUser(), body.trim(), clock.instant()));
        auditLog.record(circleId, userId, AuditAction.NOTE_ADDED, Map.of("noteId", note.getId(), "body", note.getBody()));
        // Clears the cached timeline and tells open timelines to re-fetch (after commit).
        timelineChanges.noteAdded(circleId, PersonRef.of(author.getUser()));
        return toView(note);
    }

    /** No permission check: only the timeline calls this, after its own check. */
    @Override
    @Transactional(readOnly = true)
    public List<TimelineNote> between(Long circleId, Instant from, Instant to) {
        return notes.findBetween(circleId, from, to).stream().map(NoteService::toView).toList();
    }

    private static TimelineNote toView(Note note) {
        return new TimelineNote(note.getId(), PersonRef.of(note.getAuthor()), note.getBody(), note.getCreatedAt());
    }
}
