package com.carecircle.medication;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Predicts the day a medication runs out: the first day on which a scheduled dose can't be
 * given because there aren't enough pills left. Pure logic (no database, no clock), so it's
 * unit tested directly, including against a slow day-by-day simulation.
 *
 * <h2>How, without simulating every day</h2>
 * The schedule repeats every week, so count doses per weekday once (Mon: 2, Tue: 2, ...).
 * <ol>
 *   <li>Take today's remaining doses (those not yet past).</li>
 *   <li>Skip as many whole weeks as the pills cover, with one division.</li>
 *   <li>Walk the last (at most 7) days one by one until a day needs more doses than are left.</li>
 * </ol>
 * So 30 pills and 10,000 pills take the same handful of steps: O(schedules + 7), not
 * O(days until run-out).
 *
 * <p>Known simplification: doses that are due but not yet given today are not counted; they
 * take pills when they're given, which then updates the count.
 */
public final class RefillPredictor {

    private RefillPredictor() {
    }

    /** One schedule's rule: these local times on these days. */
    public record Rule(Collection<LocalTime> timesOfDay, Set<DayOfWeek> daysOfWeek) {
    }

    /**
     * @return the run-out date in the recipient's calendar, or empty if the schedules contain no
     *         doses at all (then the pills never run out)
     */
    public static Optional<LocalDate> runsOutOn(int pillsRemaining, int pillsPerDose, List<Rule> rules,
                                                ZoneId zone, Instant now) {
        int[] dosesOn = dosesPerWeekday(rules);
        int perWeek = 0;
        for (int day = 1; day <= 7; day++) {
            perWeek += dosesOn[day];
        }
        if (perWeek == 0) {
            return Optional.empty();
        }

        long dosesLeft = pillsRemaining / pillsPerDose; // whole doses only: 5 pills at 2 per dose = 2 doses
        LocalDate today = LocalDate.ofInstant(now, zone);
        LocalTime timeNow = LocalTime.ofInstant(now, zone);

        // 1. The rest of today.
        long dosesToday = dosesLaterToday(rules, today.getDayOfWeek(), timeNow);
        if (dosesLeft < dosesToday) {
            return Optional.of(today);
        }
        dosesLeft -= dosesToday;
        LocalDate day = today.plusDays(1);

        // 2. Whole weeks, in one step.
        long weeks = dosesLeft / perWeek;
        day = day.plusWeeks(weeks);
        dosesLeft -= weeks * perWeek;

        // 3. Fewer than a week's doses are left now, so this loop ends within 7 days.
        while (dosesLeft >= dosesOn[day.getDayOfWeek().getValue()]) {
            dosesLeft -= dosesOn[day.getDayOfWeek().getValue()];
            day = day.plusDays(1);
        }
        return Optional.of(day);
    }

    /** Doses per week, e.g. 14 for "8am and 8pm every day". */
    public static int dosesPerWeek(List<Rule> rules) {
        int total = 0;
        for (int count : dosesPerWeekday(rules)) {
            total += count;
        }
        return total;
    }

    /** Index 1 = Monday ... 7 = Sunday (index 0 unused), matching DayOfWeek.getValue(). */
    private static int[] dosesPerWeekday(List<Rule> rules) {
        int[] doses = new int[8];
        for (Rule rule : rules) {
            for (DayOfWeek day : rule.daysOfWeek()) {
                doses[day.getValue()] += rule.timesOfDay().size();
            }
        }
        return doses;
    }

    private static long dosesLaterToday(List<Rule> rules, DayOfWeek today, LocalTime timeNow) {
        return rules.stream()
                .filter(rule -> rule.daysOfWeek().contains(today))
                .flatMap(rule -> rule.timesOfDay().stream())
                .filter(time -> !time.isBefore(timeNow))
                .count();
    }
}
