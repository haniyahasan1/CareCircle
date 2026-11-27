package com.carecircle.medication;

import com.carecircle.dose.DoseCalendar;
import com.carecircle.medication.RefillPredictor.Rule;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Refill dates (milestone 7's "done when": refill dates are correct in unit tests). */
class RefillPredictorTest {

    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");
    /** Monday 2027-01-04, 10:00am in Toronto: today's 8am dose has passed, 8pm hasn't. */
    private static final Instant MONDAY_10AM = Instant.parse("2027-01-04T15:00:00Z");
    private static final Set<DayOfWeek> EVERY_DAY = EnumSet.allOf(DayOfWeek.class);

    private static Rule rule(Set<DayOfWeek> days, String... times) {
        return new Rule(List.of(times).stream().map(LocalTime::parse).toList(), days);
    }

    private static LocalDate runsOut(int pills, int perDose, Rule... rules) {
        return RefillPredictor.runsOutOn(pills, perDose, List.of(rules), TORONTO, MONDAY_10AM).orElseThrow();
    }

    @Test
    void twiceADayWith30PillsLastsFifteenDoseDays() {
        // Today 8pm (1), then 2 a day: 1 + 14 * 2 = 29 doses through Jan 18. The 30th pill
        // covers the 8am dose on Jan 19, and the 8pm dose that day can't be given.
        assertThat(runsOut(30, 1, rule(EVERY_DAY, "08:00", "20:00"))).isEqualTo(LocalDate.parse("2027-01-19"));
    }

    @Test
    void twoPillsPerDoseRunOutTwiceAsFast() {
        // 30 pills = 15 doses: today 8pm + 7 days * 2 = 15 doses, so Jan 12 has none left.
        assertThat(runsOut(30, 2, rule(EVERY_DAY, "08:00", "20:00"))).isEqualTo(LocalDate.parse("2027-01-12"));
    }

    @Test
    void leftoverPillsThatDontMakeAWholeDoseDontCount() {
        // 3 pills at 2 per dose = 1 dose: today 8pm, then nothing for Tuesday.
        assertThat(runsOut(3, 2, rule(EVERY_DAY, "08:00", "20:00"))).isEqualTo(LocalDate.parse("2027-01-05"));
    }

    @Test
    void noPillsMeansTodayIfADoseIsStillToCome() {
        assertThat(runsOut(0, 1, rule(EVERY_DAY, "20:00"))).isEqualTo(LocalDate.parse("2027-01-04"));
    }

    @Test
    void noPillsButNoMoreDosesTodayMeansTheNextDoseDay() {
        assertThat(runsOut(0, 1, rule(EVERY_DAY, "08:00"))).isEqualTo(LocalDate.parse("2027-01-05"));
    }

    @Test
    void weekdayOnlySchedulesSkipTheWeekend() {
        // Mon-Fri at 8pm. 5 pills: Mon, Tue, Wed, Thu, Fri. Next dose is Monday the 11th.
        Set<DayOfWeek> weekdays = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
        assertThat(runsOut(5, 1, rule(weekdays, "20:00"))).isEqualTo(LocalDate.parse("2027-01-11"));
    }

    @Test
    void severalSchedulesAddUp() {
        // Daily 8pm plus Saturdays at noon: 8 doses a week.
        assertThat(RefillPredictor.dosesPerWeek(List.of(rule(EVERY_DAY, "20:00"),
                rule(EnumSet.of(DayOfWeek.SATURDAY), "12:00")))).isEqualTo(8);
        // Mon..Fri 8pm = 5, Sat noon + 8pm = 2 more: 7 pills reach Saturday 8pm; Sunday runs out.
        assertThat(runsOut(7, 1, rule(EVERY_DAY, "20:00"), rule(EnumSet.of(DayOfWeek.SATURDAY), "12:00")))
                .isEqualTo(LocalDate.parse("2027-01-10"));
    }

    @Test
    void aLargeSupplyIsWorkedOutWithoutWalkingEveryDay() {
        // 3,650 pills once a day = 3,650 days. Today's 8am has passed, so day 1 is tomorrow.
        assertThat(runsOut(3_650, 1, rule(EVERY_DAY, "08:00")))
                .isEqualTo(LocalDate.parse("2027-01-05").plusDays(3_650));
    }

    @Test
    void noScheduleMeansNoRunOutDate() {
        assertThat(RefillPredictor.runsOutOn(30, 1, List.of(), TORONTO, MONDAY_10AM)).isEmpty();
    }

    /**
     * The shortcut (skipping whole weeks) must give exactly the same answer as the obvious slow
     * method: list every dose one by one and count pills down. Random schedules, pill counts and
     * starting times; UTC so the slow method's DST handling doesn't differ.
     */
    @RepeatedTest(300)
    void matchesADoseByDoseSimulation() {
        Random random = new Random();
        List<Rule> rules = new ArrayList<>();
        for (int i = 0; i < 1 + random.nextInt(3); i++) {
            Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
            for (DayOfWeek day : DayOfWeek.values()) {
                if (random.nextInt(3) > 0) {
                    days.add(day);
                }
            }
            if (days.isEmpty()) {
                days.add(DayOfWeek.WEDNESDAY);
            }
            List<LocalTime> times = new ArrayList<>();
            for (int t = 0; t < 1 + random.nextInt(3); t++) {
                LocalTime time = LocalTime.of(random.nextInt(24), random.nextInt(4) * 15);
                if (!times.contains(time)) {
                    times.add(time);
                }
            }
            rules.add(new Rule(times, days));
        }
        int pills = random.nextInt(200);
        int perDose = 1 + random.nextInt(3);
        Instant now = MONDAY_10AM.plus(Duration.ofMinutes(random.nextInt(60 * 24 * 7)));

        Optional<LocalDate> fast = RefillPredictor.runsOutOn(pills, perDose, rules, ZoneOffset.UTC, now);

        assertThat(fast).isEqualTo(Optional.of(simulate(pills, perDose, rules, now)));
    }

    /** The slow, obvious method: go through every dose in order, taking pills for each. */
    private static LocalDate simulate(int pills, int perDose, List<Rule> rules, Instant now) {
        List<Instant> doses = new ArrayList<>();
        // Long enough for the slowest case: every dose a week apart.
        long days = 7L * (pills / perDose + 2);
        DoseCalendar.Window window = new DoseCalendar.Window(now, now.plus(Duration.ofDays(days)));
        for (Rule rule : rules) {
            doses.addAll(DoseCalendar.occurrences(rule.timesOfDay(), rule.daysOfWeek(), ZoneOffset.UTC, window));
        }
        doses.sort(null);
        int left = pills;
        for (Instant dose : doses) {
            if (left < perDose) {
                return LocalDate.ofInstant(dose, ZoneOffset.UTC);
            }
            left -= perDose;
        }
        throw new AssertionError("Didn't run out within " + days + " days");
    }
}
