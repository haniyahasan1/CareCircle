package com.carecircle.dose;

import com.carecircle.circle.CareCircle;
import com.carecircle.circle.CircleAccess;
import com.carecircle.circle.CirclePermission;
import com.carecircle.circle.Membership;
import com.carecircle.dose.TimelineDtos.CachedDay;
import com.carecircle.dose.TimelineDtos.TimelineItem;
import com.carecircle.dose.TimelineDtos.TimelineResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * The daily timeline: one day of doses in order, plus that day's handoff notes, read through the
 * Redis cache.
 *
 * <pre>
 *   request -> permission check -> cache hit?  yes -> add statuses -> response
 *                                              no  -> Postgres -> store in cache -> add statuses
 * </pre>
 */
@Service
public class TimelineService {

    private final ScheduledDoseRepository doses;
    private final TimelineCache cache;
    private final DoseAlerts doseAlerts;
    private final TimelineNotes timelineNotes;
    private final CircleAccess access;
    private final Clock clock;

    public TimelineService(ScheduledDoseRepository doses, TimelineCache cache, DoseAlerts doseAlerts,
                           TimelineNotes timelineNotes, CircleAccess access, Clock clock) {
        this.doses = doses;
        this.doseAlerts = doseAlerts;
        this.timelineNotes = timelineNotes;
        this.cache = cache;
        this.access = access;
        this.clock = clock;
    }

    /**
     * @param date a day in the recipient's calendar, or null for "today where the recipient lives"
     *             (which can differ from today where the caregiver is)
     */
    @Transactional(readOnly = true)
    public TimelineResponse timeline(Long userId, Long circleId, LocalDate date) {
        Membership membership = access.require(userId, circleId, CirclePermission.VIEW_CIRCLE);
        CareCircle circle = membership.getCircle();
        ZoneId zone = circle.zone();
        Instant now = clock.instant();
        LocalDate day = date != null ? date : LocalDate.ofInstant(now, zone);

        CachedDay cached = cache.get(circleId, day).orElseGet(() -> {
            CachedDay loaded = load(circleId, day, zone);
            cache.put(circleId, day, loaded);
            return loaded;
        });

        List<TimelineItem> items = cached.entries().stream()
                .map(entry -> TimelineItem.from(entry, zone, now, circle.escalationTiming()))
                .toList();
        return new TimelineResponse(day, zone.getId(), items, cached.notes());
    }

    private CachedDay load(Long circleId, LocalDate day, ZoneId zone) {
        // Midnight to midnight in the recipient's zone. On DST days that's 23 or 25 hours.
        DoseCalendar.Window window = DoseCalendar.day(day, zone);
        List<ScheduledDose> dosesOfDay = doses.findForTimeline(circleId, window.from(), window.toExclusive());
        // All the day's alerts in one query, not one query per dose.
        Map<Long, List<DoseAlerts.Alert>> alerts =
                doseAlerts.forDoses(dosesOfDay.stream().map(ScheduledDose::getId).toList());
        List<TimelineEntry> entries = dosesOfDay.stream()
                .map(dose -> TimelineEntry.from(dose, alerts.getOrDefault(dose.getId(), List.of())))
                .toList();
        return new CachedDay(entries, timelineNotes.between(circleId, window.from(), window.toExclusive()));
    }
}
