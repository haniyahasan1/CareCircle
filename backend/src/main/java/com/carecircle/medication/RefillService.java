package com.carecircle.medication;

import com.carecircle.circle.CareCircle;
import com.carecircle.circle.CircleAccess;
import com.carecircle.circle.CirclePermission;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Run-out predictions for medications (GET /api/circles/{id}/refills and the reminder job). */
@Service
public class RefillService {

    /** A refill is "needed" (highlighted, reminded) when the pills run out within this many days. */
    public static final int REMIND_DAYS_AHEAD = 7;

    /**
     * @param runsOutOn null if the medication has no scheduled doses
     * @param daysLeft  days from today (in the recipient's zone) until runsOutOn; null likewise
     */
    public record Forecast(Long circleId, String recipientName, Long medicationId, String name, String dosage,
                           int pillsRemaining, int pillsPerDose, int dosesPerWeek, LocalDate runsOutOn,
                           Long daysLeft, boolean needsRefill) {
    }

    private final MedicationRepository medications;
    private final ScheduleRepository schedules;
    private final CircleAccess access;
    private final Clock clock;

    public RefillService(MedicationRepository medications, ScheduleRepository schedules, CircleAccess access,
                         Clock clock) {
        this.medications = medications;
        this.schedules = schedules;
        this.access = access;
        this.clock = clock;
    }

    /** Every active medication of the circle, soonest run-out first. */
    @Transactional(readOnly = true)
    public List<Forecast> forCircle(Long userId, Long circleId) {
        CareCircle circle = access.require(userId, circleId, CirclePermission.VIEW_CIRCLE).getCircle();
        List<Medication> active = medications.findByCircleIdAndActiveTrueOrderByNameAsc(circleId);
        Map<Long, List<Schedule>> byMedication = group(active.isEmpty() ? List.of()
                : schedules.findAllForMedications(active.stream().map(Medication::getId).toList()));
        return active.stream()
                .map(medication -> forecast(circle, medication, byMedication.getOrDefault(medication.getId(), List.of())))
                .sorted(SOONEST_FIRST)
                .toList();
    }

    /** All active medications of all circles that run out within a week (for the daily reminder). */
    @Transactional(readOnly = true)
    public List<Forecast> needingRefill() {
        Map<Long, List<Schedule>> byMedication = group(schedules.findAllActiveWithCircle());
        List<Forecast> result = new ArrayList<>();
        for (List<Schedule> medicationSchedules : byMedication.values()) {
            Medication medication = medicationSchedules.getFirst().getMedication();
            Forecast forecast = forecast(medication.getCircle(), medication, medicationSchedules);
            if (forecast.needsRefill()) {
                result.add(forecast);
            }
        }
        return result;
    }

    private Forecast forecast(CareCircle circle, Medication medication, List<Schedule> medicationSchedules) {
        List<RefillPredictor.Rule> rules = medicationSchedules.stream()
                .map(s -> new RefillPredictor.Rule(s.getTimesOfDay(), s.daysOfWeek()))
                .toList();
        Instant now = clock.instant();
        Optional<LocalDate> runsOut = RefillPredictor.runsOutOn(medication.getPillsRemaining(),
                medication.getPillsPerDose(), rules, circle.zone(), now);
        Long daysLeft = runsOut
                .map(date -> ChronoUnit.DAYS.between(LocalDate.ofInstant(now, circle.zone()), date))
                .orElse(null);
        return new Forecast(circle.getId(), circle.getRecipientName(), medication.getId(), medication.getName(),
                medication.getDosage(), medication.getPillsRemaining(), medication.getPillsPerDose(),
                RefillPredictor.dosesPerWeek(rules), runsOut.orElse(null), daysLeft,
                daysLeft != null && daysLeft <= REMIND_DAYS_AHEAD);
    }

    /** One pass over the schedules, grouped by medication id (insertion order kept). */
    private static Map<Long, List<Schedule>> group(List<Schedule> all) {
        Map<Long, List<Schedule>> byMedication = new LinkedHashMap<>();
        for (Schedule schedule : all) {
            byMedication.computeIfAbsent(schedule.getMedication().getId(), id -> new ArrayList<>()).add(schedule);
        }
        return byMedication;
    }

    /** Soonest run-out first; medications that never run out last, then by name. */
    private static final Comparator<Forecast> SOONEST_FIRST = Comparator
            .comparing(Forecast::runsOutOn, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Forecast::name, String.CASE_INSENSITIVE_ORDER);
}
