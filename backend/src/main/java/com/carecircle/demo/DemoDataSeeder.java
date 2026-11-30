package com.carecircle.demo;

import com.carecircle.auth.AuthDtos.RegisterRequest;
import com.carecircle.auth.AuthService;
import com.carecircle.auth.UserRepository;
import com.carecircle.circle.CircleDtos.CreateCircleRequest;
import com.carecircle.circle.CircleDtos.CreateInviteRequest;
import com.carecircle.circle.CircleService;
import com.carecircle.circle.InviteService;
import com.carecircle.circle.Role;
import com.carecircle.dose.DoseCalendar;
import com.carecircle.medication.MedicationDtos.MedicationRequest;
import com.carecircle.medication.MedicationDtos.ScheduleRequest;
import com.carecircle.medication.MedicationDtos.ScheduleResponse;
import com.carecircle.medication.MedicationService;
import com.carecircle.medication.ScheduleService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Creates the demo circle at startup, once (skipped if the demo account already exists).
 * Everything is fictional: people, phone numbers (555-01xx) and medications.
 *
 * <p>The people, circle, invites, medications and schedules go through the normal services, so
 * the demo obeys every rule the app does. Only the past month of history is inserted directly,
 * because the app (rightly) has no way to record a dose in the past.
 */
@Component
@ConditionalOnProperty(name = "carecircle.demo.enabled", havingValue = "true")
class DemoDataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private static final Set<DayOfWeek> EVERY_DAY = EnumSet.allOf(DayOfWeek.class);
    private static final int HISTORY_DAYS = 30;

    private final UserRepository users;
    private final AuthService auth;
    private final CircleService circles;
    private final InviteService invites;
    private final MedicationService medications;
    private final ScheduleService schedules;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Clock clock;

    DemoDataSeeder(UserRepository users, AuthService auth, CircleService circles, InviteService invites,
                   MedicationService medications, ScheduleService schedules, JdbcTemplate jdbc,
                   TransactionTemplate transaction, Clock clock) {
        this.users = users;
        this.auth = auth;
        this.circles = circles;
        this.invites = invites;
        this.medications = medications;
        this.schedules = schedules;
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void seed() {
        if (users.existsByEmail(DemoAccounts.SARA_EMAIL)) {
            log.info("Demo data already present");
            return;
        }
        long sara = register("Sara Demo", DemoAccounts.SARA_EMAIL, "+15550100001");
        long omar = register("Omar Demo", DemoAccounts.OMAR_EMAIL, "+15550100002");
        long priya = register("Priya Demo", DemoAccounts.PRIYA_EMAIL, "+15550100003");
        long lena = register("Lena Demo", DemoAccounts.LENA_EMAIL, "+15550100004");

        long circleId = circles.create(sara, new CreateCircleRequest("Grandma Rose", ZONE.getId())).id();
        join(sara, circleId, omar, DemoAccounts.OMAR_EMAIL, Role.CAREGIVER);
        join(sara, circleId, priya, DemoAccounts.PRIYA_EMAIL, Role.CAREGIVER);
        join(sara, circleId, lena, DemoAccounts.LENA_EMAIL, Role.VIEWER);

        long fictionalol = medication(sara, circleId, "Fictionalol", "10 mg", "With breakfast and dinner", 41);
        long calmazine = medication(sara, circleId, "Calmazine", "5 mg", "With lunch", 4); // runs out soon
        long sleepwell = medication(sara, circleId, "Sleepwell", "1 tablet", "At bedtime", 58);

        List<ScheduleResponse> created = List.of(
                schedule(sara, fictionalol, List.of("08:00", "20:00"), EVERY_DAY, omar),
                schedule(sara, calmazine, List.of("12:30"), EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), priya),
                schedule(sara, sleepwell, List.of("21:30"), EVERY_DAY, null));

        transaction.executeWithoutResult(status -> {
            created.forEach(s -> insertHistory(s, List.of(sara, omar, priya)));
            insertNotes(circleId, omar, priya, sara);
        });
        log.info("Demo data created: log in as {} / {}", DemoAccounts.SARA_EMAIL, DemoAccounts.PASSWORD);
    }

    private long register(String name, String email, String phone) {
        return auth.register(new RegisterRequest(name, email, DemoAccounts.PASSWORD, phone)).user().id();
    }

    /** The real invite flow: create the link, then accept it as the invited person. */
    private void join(long adminId, long circleId, long userId, String email, Role role) {
        String url = invites.create(adminId, circleId, new CreateInviteRequest(email, role)).inviteUrl();
        invites.accept(userId, url.substring(url.lastIndexOf('/') + 1));
    }

    private long medication(long adminId, long circleId, String name, String dosage, String instructions, int pills) {
        return medications.create(adminId, circleId, new MedicationRequest(name, dosage, instructions, pills, 1)).id();
    }

    private ScheduleResponse schedule(long adminId, long medicationId, List<String> times, Set<DayOfWeek> days,
                                      Long assignee) {
        return schedules.create(adminId, medicationId, new ScheduleRequest(
                times.stream().map(java.time.LocalTime::parse).toList(), days, assignee));
    }

    /**
     * A believable month: mostly given on time, some late, a few skipped or missed. Doses from
     * the last 90 minutes stay pending so today's timeline shows "due" and "late" ones.
     * A fixed random seed makes the demo the same every time it's created.
     */
    private void insertHistory(ScheduleResponse schedule, List<Long> caregivers) {
        Random random = new Random(schedule.id());
        Instant now = clock.instant();
        DoseCalendar.Window month = new DoseCalendar.Window(now.minus(Duration.ofDays(HISTORY_DAYS)), now);
        for (Instant dueAt : DoseCalendar.occurrences(schedule.timesOfDay(), Set.copyOf(schedule.daysOfWeek()),
                ZONE, month)) {
            if (dueAt.isAfter(now.minus(Duration.ofMinutes(90)))) {
                insert(schedule, dueAt, "PENDING", null, null, null);
                continue;
            }
            long who = schedule.assignedTo() != null && random.nextInt(4) > 0
                    ? schedule.assignedTo().userId() : caregivers.get(random.nextInt(caregivers.size()));
            int roll = random.nextInt(100);
            if (roll < 80) {
                insert(schedule, dueAt, "GIVEN", who, dueAt.plus(Duration.ofMinutes(random.nextInt(12))), null);
            } else if (roll < 90) {
                insert(schedule, dueAt, "GIVEN", who, dueAt.plus(Duration.ofMinutes(20 + random.nextInt(40))), null);
            } else if (roll < 95) {
                insert(schedule, dueAt, "SKIPPED", who, dueAt.plus(Duration.ofMinutes(5)),
                        random.nextBoolean() ? "Refused" : "Asleep or away");
            } else {
                insert(schedule, dueAt, "PENDING", null, null, null); // missed
            }
        }
    }

    private void insert(ScheduleResponse schedule, Instant dueAt, String status, Long by, Instant at, String reason) {
        jdbc.update("""
                INSERT INTO scheduled_doses (medication_id, schedule_id, due_at, status, administered_by,
                                             administered_at, skip_reason, escalation_started_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (schedule_id, due_at) DO NOTHING
                """, schedule.medicationId(), schedule.id(), Timestamp.from(dueAt), status, by,
                at == null ? null : Timestamp.from(at), reason,
                // Mark old doses as already escalated, so the demo doesn't send a month of alerts.
                Timestamp.from(dueAt));
    }

    private void insertNotes(long circleId, long omar, long priya, long sara) {
        Instant now = clock.instant();
        Object[][] notes = {
                {omar, Duration.ofDays(3), "Ate less at dinner, seemed tired. Keep an eye on it."},
                {priya, Duration.ofDays(2), "Doctor's appointment went well. No changes to medication."},
                {sara, Duration.ofDays(1), "Picked up Fictionalol. Calmazine still needs a refill."},
                {omar, Duration.ofHours(2), "Good morning, had a full breakfast and a short walk."},
        };
        for (Object[] note : notes) {
            jdbc.update("INSERT INTO notes (circle_id, author_id, body, created_at) VALUES (?, ?, ?, ?)",
                    circleId, note[0], note[2], Timestamp.from(now.minus((Duration) note[1])));
        }
    }
}
