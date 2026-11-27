package com.carecircle.dose;

import com.carecircle.common.security.CurrentUserId;
import com.carecircle.dose.TimelineDtos.TimelineResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
public class TimelineController {

    private final TimelineService timelineService;

    public TimelineController(TimelineService timelineService) {
        this.timelineService = timelineService;
    }

    /** GET /api/circles/7/timeline?date=2026-11-27 (date is optional; default is today). */
    @GetMapping("/api/circles/{circleId}/timeline")
    public TimelineResponse timeline(@CurrentUserId Long userId, @PathVariable Long circleId,
                                     @RequestParam(required = false)
                                     @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return timelineService.timeline(userId, circleId, date);
    }
}
