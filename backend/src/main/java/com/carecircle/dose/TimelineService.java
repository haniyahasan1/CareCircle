package com.carecircle.dose;

import com.carecircle.circle.CircleAccess;
import com.carecircle.circle.CirclePermission;
import com.carecircle.circle.Membership;
import com.carecircle.dose.TimelineDtos.TimelineItem;
import com.carecircle.dose.TimelineDtos.TimelineResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * The daily timeline: one day of doses in order, read through the Redis cache.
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
    private final CircleAccess access;
    private final Clock clock;

    public TimelineService(ScheduledDoseRepository doses, TimelineCache cache, CircleAccess access, Clock clock) {
        this.doses = doses;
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
        ZoneId zone = membership.getCircle().zone();
        Instant now = clock.instant();
        LocalDate day = date != null ? date : LocalDate.ofInstant(now, zone);

        List<TimelineEntry> entries = cache.get(circleId, day).orElseGet(() -> {
            List<TimelineEntry> loaded = load(circleId, day, zone);
            cache.put(circleId, day, loaded);
            return loaded;
        });

        List<TimelineItem> items = entries.stream().map(entry -> TimelineItem.from(entry, zone, now)).toList();
        return new TimelineResponse(day, zone.getId(), items);
    }

    private List<TimelineEntry> load(Long circleId, LocalDate day, ZoneId zone) {
        // Midnight to midnight in the recipient's zone. On DST days that's 23 or 25 hours.
        DoseCalendar.Window window = DoseCalendar.day(day, zone);
        return doses.findForTimeline(circleId, window.from(), window.toExclusive()).stream()
                .map(TimelineEntry::from)
                .toList();
    }
}
