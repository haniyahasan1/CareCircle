package com.carecircle.dose;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for turning schedule rules into UTC instants, including both 2027 daylight saving
 * changes in Toronto: clocks go forward on Sunday March 14 and back on Sunday November 7.
 */
class DoseCalendarTest {

    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");
    private static final Set<DayOfWeek> EVERY_DAY = EnumSet.allOf(DayOfWeek.class);

    /** All occurrences on the given local dates (inclusive), in Toronto. */
    private static List<Instant> occurrences(List<String> times, Set<DayOfWeek> days, String firstDate,
                                             String lastDate) {
        DoseCalendar.Window window = new DoseCalendar.Window(
                LocalDate.parse(firstDate).atStartOfDay(TORONTO).toInstant(),
                LocalDate.parse(lastDate).plusDays(1).atStartOfDay(TORONTO).toInstant());
        return DoseCalendar.occurrences(times.stream().map(LocalTime::parse).toList(), days, TORONTO, window);
    }

    private static List<LocalTime> localTimes(List<Instant> instants) {
        return instants.stream().map(instant -> LocalTime.ofInstant(instant, TORONTO)).toList();
    }

    @Nested
    @DisplayName("8:00am stays 8:00am")
    class DaylightSaving {

        @Test
        void acrossTheMarchChange() {
            List<Instant> doses = occurrences(List.of("08:00"), EVERY_DAY, "2027-03-13", "2027-03-15");

            // The UTC time moves by an hour (EST is UTC-5, EDT is UTC-4)...
            assertThat(doses).containsExactly(
                    Instant.parse("2027-03-13T13:00:00Z"),   // Saturday, EST
                    Instant.parse("2027-03-14T12:00:00Z"),   // Sunday, the change day, EDT
                    Instant.parse("2027-03-15T12:00:00Z"));  // Monday, EDT
            // ...so that the time on Mom's kitchen clock doesn't.
            assertThat(localTimes(doses)).containsOnly(LocalTime.of(8, 0));
        }

        @Test
        void acrossTheNovemberChange() {
            List<Instant> doses = occurrences(List.of("08:00"), EVERY_DAY, "2027-11-06", "2027-11-08");

            assertThat(doses).containsExactly(
                    Instant.parse("2027-11-06T12:00:00Z"),   // Saturday, EDT
                    Instant.parse("2027-11-07T13:00:00Z"),   // Sunday, the change day, EST
                    Instant.parse("2027-11-08T13:00:00Z"));  // Monday, EST
            assertThat(localTimes(doses)).containsOnly(LocalTime.of(8, 0));
        }

        @Test
        void naiveFixedUtcTimeWouldDrift() {
            // The bug this design avoids: repeating the winter UTC time (13:00Z) every day.
            Instant summerDoseAtWinterUtcTime = Instant.parse("2027-03-15T13:00:00Z");
            assertThat(LocalTime.ofInstant(summerDoseAtWinterUtcTime, TORONTO)).isEqualTo(LocalTime.of(9, 0));
        }
    }

    @Nested
    @DisplayName("the hours that don't exist or happen twice")
    class AmbiguousLocalTimes {

        @Test
        void aTimeInTheSpringGapMovesForwardByAnHour() {
            // On March 14, 2027 clocks jump from 1:59:59 to 3:00. 2:30am never happens.
            List<Instant> doses = occurrences(List.of("02:30"), EVERY_DAY, "2027-03-14", "2027-03-14");

            assertThat(doses).containsExactly(Instant.parse("2027-03-14T07:30:00Z"));
            assertThat(localTimes(doses)).containsExactly(LocalTime.of(3, 30));
        }

        @Test
        void aTimeInTheAutumnOverlapIsGivenOnceAtTheFirstOccurrence() {
            // On November 7, 2027, 1:00-1:59am happens twice (first EDT, then EST).
            List<Instant> doses = occurrences(List.of("01:30"), EVERY_DAY, "2027-11-07", "2027-11-07");

            assertThat(doses).containsExactly(Instant.parse("2027-11-07T05:30:00Z")); // 1:30 EDT
        }

        @Test
        void twoTimesThatCollideInTheGapBecomeOneDose() {
            // 2:30 shifts to 3:30, which is also scheduled: one dose, not two at the same moment.
            List<Instant> doses = occurrences(List.of("02:30", "03:30"), EVERY_DAY, "2027-03-14", "2027-03-14");

            assertThat(doses).containsExactly(Instant.parse("2027-03-14T07:30:00Z"));
        }
    }

    @Nested
    class Rules {

        @Test
        void onlyOnTheChosenDaysInTimeOrder() {
            // Week of Monday 2027-01-04.
            List<Instant> doses = occurrences(List.of("20:00", "08:00"),
                    EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), "2027-01-04", "2027-01-10");

            assertThat(doses).extracting(instant -> instant.atZone(TORONTO).toLocalDateTime().toString())
                    .containsExactly("2027-01-04T08:00", "2027-01-04T20:00", "2027-01-06T08:00", "2027-01-06T20:00");
        }

        @Test
        void usesTheRecipientsZoneNotUtc() {
            // India has no DST and a half-hour offset (UTC+5:30): 8am there is 2:30am UTC.
            ZoneId kolkata = ZoneId.of("Asia/Kolkata");
            LocalDate day = LocalDate.parse("2027-03-14");

            List<Instant> doses = DoseCalendar.occurrences(List.of(LocalTime.of(8, 0)), EVERY_DAY, kolkata,
                    DoseCalendar.day(day, kolkata));

            assertThat(doses).containsExactly(Instant.parse("2027-03-14T02:30:00Z"));
        }
    }

    @Nested
    class Windows {

        @Test
        void generationCoversTheRestOfTodayAndSevenMoreDays() {
            Instant now = Instant.parse("2027-01-04T15:00:00Z"); // Monday 10:00am in Toronto

            DoseCalendar.Window window = DoseCalendar.generationWindow(TORONTO, now, 7);
            List<Instant> doses = DoseCalendar.occurrences(
                    List.of(LocalTime.of(8, 0), LocalTime.of(20, 0)), EVERY_DAY, TORONTO, window);

            // Today's 8am has passed, so: today 20:00, then 2 a day for 7 days.
            assertThat(doses).hasSize(1 + 7 * 2);
            assertThat(doses.getFirst()).isEqualTo(Instant.parse("2027-01-05T01:00:00Z")); // Mon 20:00
            assertThat(doses.getLast().atZone(TORONTO).toLocalDateTime().toString()).isEqualTo("2027-01-11T20:00");
        }

        @Test
        void aDayIs23HoursLongWhenClocksSpringForward() {
            DoseCalendar.Window day = DoseCalendar.day(LocalDate.parse("2027-03-14"), TORONTO);

            assertThat(Duration.between(day.from(), day.toExclusive())).hasHours(23);
        }

        @Test
        void aDayIs25HoursLongWhenClocksFallBack() {
            DoseCalendar.Window day = DoseCalendar.day(LocalDate.parse("2027-11-07"), TORONTO);

            assertThat(Duration.between(day.from(), day.toExclusive())).hasHours(25);
        }
    }
}
