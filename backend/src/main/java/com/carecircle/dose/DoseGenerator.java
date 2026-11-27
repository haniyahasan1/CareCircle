package com.carecircle.dose;

import com.carecircle.medication.Medication;
import com.carecircle.medication.MedicationRepository;
import com.carecircle.medication.Schedule;
import com.carecircle.medication.ScheduleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Creates the concrete dose rows from the schedules, for today plus the next 7 days.
 *
 * <h2>Idempotent: running it twice creates nothing new</h2>
 * The table has a unique constraint on (schedule_id, due_at), and inserts use
 * {@code ON CONFLICT DO NOTHING}. A dose that already exists is skipped by the database itself,
 * which stays correct even if two copies of the app run the job at the same moment. (Checking
 * "does it exist?" in Java first would not: both copies could check, see nothing, and insert.)
 *
 * <h2>Two entry points</h2>
 * <ul>
 *   <li>{@link #generateUpcoming()}: every schedule, run nightly and at startup. Only adds.</li>
 *   <li>{@link #syncMedication(Long)}: one medication, right after it or a schedule changes.
 *       Adds missing doses and removes upcoming ones that no longer match the schedule.</li>
 * </ul>
 */
@Service
public class DoseGenerator {

    private static final Logger log = LoggerFactory.getLogger(DoseGenerator.class);

    private static final String INSERT_DOSE = """
            INSERT INTO scheduled_doses (medication_id, schedule_id, due_at, status)
            VALUES (?, ?, ?, 'PENDING')
            ON CONFLICT (schedule_id, due_at) DO NOTHING
            """;

    /** A dose that should exist, before it's inserted. */
    record PlannedDose(Long circleId, Long medicationId, Long scheduleId, Instant dueAt) {

        DoseKey key() {
            return new DoseKey(scheduleId, dueAt);
        }
    }

    /** What makes a dose unique: the same pair as the database's unique constraint. */
    record DoseKey(Long scheduleId, Instant dueAt) {
    }

    private final ScheduleRepository schedules;
    private final MedicationRepository medications;
    private final ScheduledDoseRepository doses;
    private final JdbcTemplate jdbc;
    private final TimelineChanges timelineChanges;
    private final DoseProperties properties;
    private final Clock clock;

    public DoseGenerator(ScheduleRepository schedules, MedicationRepository medications,
                         ScheduledDoseRepository doses, JdbcTemplate jdbc, TimelineChanges timelineChanges,
                         DoseProperties properties, Clock clock) {
        this.schedules = schedules;
        this.medications = medications;
        this.doses = doses;
        this.jdbc = jdbc;
        this.timelineChanges = timelineChanges;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Fills in the next week of doses for every active medication.
     *
     * @return how many new doses were inserted (0 if it already ran today)
     */
    @Transactional
    public int generateUpcoming() {
        Instant now = clock.instant();
        List<PlannedDose> planned = new ArrayList<>();
        // One query loads every schedule with its medication and circle (for the time zone).
        for (Schedule schedule : schedules.findAllActiveWithCircle()) {
            planned.addAll(plan(schedule, schedule.getMedication().getCircle().zone(), now));
        }

        int[] inserted = insert(planned);
        int total = 0;
        Set<Long> changedCircles = new HashSet<>();
        for (int i = 0; i < inserted.length; i++) {
            if (inserted[i] > 0) {
                total += inserted[i];
                changedCircles.add(planned.get(i).circleId());
            }
        }
        changedCircles.forEach(timelineChanges::timelineChanged);
        log.info("Dose generation: {} planned, {} new", planned.size(), total);
        return total;
    }

    /**
     * Makes one medication's upcoming doses match its current schedules. Runs inside the
     * transaction of the change that triggered it (see DoseSyncListener).
     *
     * <p>Only doses that are still PENDING and not yet due are touched. A dose that's already
     * given, skipped, or due right now stays as it is. Doses whose time didn't change keep their
     * id, which matters once caregivers mark doses by id (milestone 4).
     */
    @Transactional
    public void syncMedication(Long medicationId) {
        Medication medication = medications.findById(medicationId).orElseThrow();
        Long circleId = medication.getCircle().getId();
        ZoneId zone = medication.getCircle().zone();
        Instant now = clock.instant();

        List<PlannedDose> wanted = new ArrayList<>();
        if (medication.isActive()) {
            for (Schedule schedule : schedules.findAllForMedication(medicationId)) {
                wanted.addAll(plan(schedule, zone, now));
            }
        }

        // HashSet lookups keep this O(existing + wanted), not O(existing x wanted).
        Set<DoseKey> wantedKeys = new HashSet<>();
        wanted.forEach(dose -> wantedKeys.add(dose.key()));
        List<Long> obsolete = doses.findPendingFrom(medicationId, now).stream()
                .filter(existing -> !wantedKeys.contains(new DoseKey(existing.scheduleId(), existing.dueAt())))
                .map(PendingDose::id)
                .toList();
        if (!obsolete.isEmpty()) {
            doses.deleteByIds(obsolete);
        }
        insert(wanted); // existing doses are skipped by ON CONFLICT DO NOTHING

        timelineChanges.timelineChanged(circleId);
    }

    private List<PlannedDose> plan(Schedule schedule, ZoneId zone, Instant now) {
        DoseCalendar.Window window = DoseCalendar.generationWindow(zone, now, properties.daysAhead());
        Long circleId = schedule.getMedication().getCircle().getId();
        Long medicationId = schedule.getMedication().getId();
        return DoseCalendar.occurrences(schedule.getTimesOfDay(), schedule.daysOfWeek(), zone, window).stream()
                .map(dueAt -> new PlannedDose(circleId, medicationId, schedule.getId(), dueAt))
                .toList();
    }

    /**
     * Inserts all planned doses in one JDBC batch (one round trip to the database instead of one
     * per dose). Plain SQL because JPA has no "insert, or skip if it exists".
     *
     * @return for each planned dose, 1 if it was inserted and 0 if it already existed
     */
    private int[] insert(List<PlannedDose> planned) {
        if (planned.isEmpty()) {
            return new int[0];
        }
        List<Object[]> rows = planned.stream()
                .map(dose -> new Object[] {dose.medicationId(), dose.scheduleId(),
                        OffsetDateTime.ofInstant(dose.dueAt(), ZoneOffset.UTC)})
                .toList();
        return jdbc.batchUpdate(INSERT_DOSE, rows);
    }
}
