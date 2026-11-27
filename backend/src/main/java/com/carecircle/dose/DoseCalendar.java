package com.carecircle.dose;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Turns a schedule rule ("08:00 and 20:00, every day, in America/Toronto") into concrete UTC
 * instants. Pure functions only: no database and no clock, so it's easy to unit test.
 *
 * <h2>Why daylight saving time doesn't break 8am</h2>
 * The wrong way is to convert "08:00 Toronto" to UTC once (13:00Z in winter) and repeat that
 * UTC time every 24 hours: after the March change, 13:00Z is 9am in Toronto. Instead we
 * combine each <em>local date</em> with the <em>local time</em> and only then convert:
 * <pre>
 *   2027-03-13 08:00 America/Toronto (EST, UTC-5)  ->  2027-03-13T13:00Z
 *   2027-03-15 08:00 America/Toronto (EDT, UTC-4)  ->  2027-03-15T12:00Z
 * </pre>
 * Different UTC times, same 8am on the kitchen clock.
 *
 * <h2>The two awkward hours</h2>
 * {@link ZonedDateTime#of} handles the cases where local time is ambiguous:
 * <ul>
 *   <li><b>Gap</b> (spring forward, clocks jump 2:00 to 3:00): 2:30am doesn't exist that night,
 *       so a 2:30 dose moves forward by the length of the gap, to 3:30am.</li>
 *   <li><b>Overlap</b> (fall back, 1:00 to 2:00 happens twice): a 1:30 dose uses the
 *       <em>first</em> 1:30 (the earlier offset), so it is given once, not twice.</li>
 * </ul>
 */
public final class DoseCalendar {

    private DoseCalendar() {
    }

    /** A half-open range of instants: {@code from <= t < toExclusive}. */
    public record Window(Instant from, Instant toExclusive) {
    }

    /**
     * How far ahead doses are generated: from now until the end of the {@code daysAhead}-th
     * day after today, counted in the recipient's calendar. With daysAhead = 7 on a Monday,
     * that's the rest of Monday plus all of the next Monday.
     */
    public static Window generationWindow(ZoneId zone, Instant now, int daysAhead) {
        LocalDate today = LocalDate.ofInstant(now, zone);
        // atStartOfDay (not "plus 24 hours") because a day is 23 or 25 hours long when DST changes.
        Instant end = today.plusDays(daysAhead + 1L).atStartOfDay(zone).toInstant();
        return new Window(now, end);
    }

    /** One calendar day in the recipient's zone, as UTC instants: [midnight, next midnight). */
    public static Window day(LocalDate date, ZoneId zone) {
        return new Window(date.atStartOfDay(zone).toInstant(), date.plusDays(1).atStartOfDay(zone).toInstant());
    }

    /**
     * Every dose instant in the window, earliest first, without duplicates.
     * Runs in O(days x times), e.g. 8 days x 3 times = 24 steps.
     */
    public static List<Instant> occurrences(Collection<LocalTime> timesOfDay, Set<DayOfWeek> daysOfWeek,
                                            ZoneId zone, Window window) {
        List<LocalTime> times = timesOfDay.stream().sorted().toList();
        List<Instant> result = new ArrayList<>();

        LocalDate lastDate = LocalDate.ofInstant(window.toExclusive(), zone);
        for (LocalDate date = LocalDate.ofInstant(window.from(), zone); !date.isAfter(lastDate);
             date = date.plusDays(1)) {
            if (!daysOfWeek.contains(date.getDayOfWeek())) {
                continue;
            }
            for (LocalTime time : times) {
                Instant instant = ZonedDateTime.of(date, time, zone).toInstant();
                boolean inWindow = !instant.isBefore(window.from()) && instant.isBefore(window.toExclusive());
                // On the spring-forward night, 2:30 shifts to 3:30. If 3:30 is also scheduled,
                // both land on the same instant; keep one dose rather than give two at once.
                // Results are produced in time order, so a duplicate can only be the previous one.
                boolean duplicate = !result.isEmpty() && result.getLast().equals(instant);
                if (inWindow && !duplicate) {
                    result.add(instant);
                }
            }
        }
        return result;
    }
}
