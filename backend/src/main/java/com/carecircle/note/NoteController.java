package com.carecircle.note;

import com.carecircle.common.security.CurrentUserId;
import com.carecircle.dose.TimelineNotes.TimelineNote;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * POST /api/circles/{id}/notes: admins and caregivers (WRITE_NOTES). Notes are read as part of
 * the timeline (GET /api/circles/{id}/timeline).
 */
@RestController
class NoteController {

    record NoteRequest(@NotBlank @Size(max = 1000) String body) {
    }

    private final NoteService noteService;

    NoteController(NoteService noteService) {
        this.noteService = noteService;
    }

    @PostMapping("/api/circles/{circleId}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    public TimelineNote add(@CurrentUserId Long userId, @PathVariable Long circleId,
                            @Valid @RequestBody NoteRequest request) {
        return noteService.add(userId, circleId, request.body());
    }
}
