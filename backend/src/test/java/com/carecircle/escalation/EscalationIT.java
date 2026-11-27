package com.carecircle.escalation;

import com.carecircle.AbstractIntegrationTest;
import com.carecircle.common.outbox.MessagingConfig;
import com.carecircle.notification.FakeNotifier;
import com.carecircle.notification.FakeNotifier.SentSms;
import com.carecircle.notification.Notifier;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Milestone 6's acceptance test, against real Postgres and RabbitMQ with a controllable clock:
 * the three alerts go to the right people in order, and logging the dose at +20 minutes stops
 * the rest.
 *
 * <p>The circle: Sara (admin, 1st in the alert order), Omar (caregiver, 2nd, assigned to the
 * medication), Priya (caregiver, 3rd). So the chain is Omar at +15, Priya at +30, Sara at +60.
 *
 * <p>Moving the clock forward is instant; the app then notices within a second or two (the
 * scanner, outbox relay and wait hop all run fast in tests), so assertions use await().
 */
class EscalationIT extends AbstractIntegrationTest {

    private static final Duration NOTHING_HAPPENS_WINDOW = Duration.ofMillis(2_500);

    @Autowired
    Notifier notifier;

    @Autowired
    RabbitTemplate rabbit;

    private String saraPhone;
    private String omarPhone;
    private String priyaPhone;
    private TestUser sara;
    private TestUser omar;
    private long circleId;
    private long doseId;
    private Instant dueAt;

    @BeforeEach
    void aDoseAssignedToOmarThatIsDueNow() throws Exception {
        saraPhone = fakePhone();
        omarPhone = fakePhone();
        priyaPhone = fakePhone();
        sara = registerUserWithPhone("Sara", saraPhone);
        circleId = createCircle(sara, "Grandma Rose");
        omar = joinWithPhone("Omar", omarPhone);
        joinWithPhone("Priya", priyaPhone);

        long medicationId = createMedication(sara, circleId, "Fictionalol");
        long scheduleId = createSchedule(sara, medicationId, List.of("03:17"), List.of("MONDAY"), omar.id())
                .get("id").asLong();
        dueAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        doseId = jdbc.queryForObject(
                "INSERT INTO scheduled_doses (medication_id, schedule_id, due_at) VALUES (?, ?, ?) RETURNING id",
                Long.class, medicationId, scheduleId, Timestamp.from(dueAt));
    }

    private TestUser joinWithPhone(String name, String phone) throws Exception {
        TestUser user = registerUserWithPhone(name, phone);
        String token = createInviteToken(sara, circleId, user.email(), "CAREGIVER");
        perform(post("/api/invites/{token}/accept", token), user).andExpect(status().isOk());
        return user;
    }

    private FakeNotifier sms() {
        return (FakeNotifier) notifier;
    }

    /** Every text this circle's three people received, oldest first. */
    private List<SentSms> texts() {
        return sms().sentToAny(List.of(saraPhone, omarPhone, priyaPhone));
    }

    private void minutesAfterDue(int minutes) {
        clock.travelTo(dueAt.plus(Duration.ofMinutes(minutes)));
    }

    private void awaitTexts(int count) {
        await().atMost(Duration.ofSeconds(10)).until(() -> texts().size() >= count);
    }

    /** Waits a moment and checks that no new text arrived. */
    private void assertNoNewTexts(int expectedTotal) throws InterruptedException {
        Thread.sleep(NOTHING_HAPPENS_WINDOW.toMillis());
        assertThat(texts()).hasSize(expectedTotal);
    }

    private List<Map<String, Object>> escalationRows() {
        return jdbc.queryForList("""
                SELECT e.step, e.outcome, u.name FROM escalations e LEFT JOIN users u ON u.id = e.notified_user_id
                WHERE e.dose_id = ? ORDER BY e.step""", doseId);
    }

    @Test
    void threeAlertsGoToTheRightPeopleInOrder() throws Exception {
        // The scanner notices the due dose and starts the chain (via the outbox and RabbitMQ).
        await().atMost(Duration.ofSeconds(5)).until(() -> jdbc.queryForObject(
                "SELECT escalation_started_at IS NOT NULL FROM scheduled_doses WHERE id = ?", Boolean.class, doseId));

        minutesAfterDue(14);
        assertNoNewTexts(0); // not yet

        minutesAfterDue(15);
        awaitTexts(1);
        minutesAfterDue(29);
        assertNoNewTexts(1);

        minutesAfterDue(30);
        awaitTexts(2);
        minutesAfterDue(59);
        assertNoNewTexts(2);

        minutesAfterDue(60);
        awaitTexts(3);
        assertNoNewTexts(3); // the chain ends after the admin

        List<SentSms> texts = texts();
        assertThat(texts).extracting(SentSms::to).containsExactly(omarPhone, priyaPhone, saraPhone);
        assertThat(texts.get(0).message())
                .startsWith("CareCircle: Grandma Rose's ")
                .contains("dose of Fictionalol (10 mg) hasn't been marked as given")
                .endsWith("(Alert 1 of 3)");
        assertThat(texts.get(2).message()).contains("MISSED").endsWith("(Alert 3 of 3)");
        assertThat(escalationRows()).extracting(row -> row.get("step") + " " + row.get("outcome") + " " + row.get("name"))
                .containsExactly("1 SENT Omar", "2 SENT Priya", "3 SENT Sara");

        // The timeline says "missed" and lists the alerts.
        JsonNode item = json(perform(get("/api/circles/{c}/timeline", circleId)
                .param("date", dueAt.atZone(java.time.ZoneId.of("America/Toronto")).toLocalDate().toString()),
                login(sara))).at("/items/0");
        assertThat(item.get("status").asText()).isEqualTo("MISSED");
        assertThat(item.get("alerts")).extracting(alert -> alert.at("/notified/name").asText())
                .containsExactly("Omar", "Priya", "Sara");
    }

    @Test
    void loggingTheDoseAtTwentyMinutesStopsTheRemainingSteps() throws Exception {
        minutesAfterDue(15);
        awaitTexts(1);

        minutesAfterDue(20);
        perform(post("/api/doses/{id}/administer", doseId), login(omar)).andExpect(status().isOk());

        minutesAfterDue(30);
        await().atMost(Duration.ofSeconds(10)).until(() -> escalationRows().size() == 2);
        minutesAfterDue(60);
        assertNoNewTexts(1);

        assertThat(texts()).extracting(SentSms::to).containsExactly(omarPhone);
        assertThat(escalationRows()).extracting(row -> row.get("step") + " " + row.get("outcome"))
                .containsExactly("1 SENT", "2 CANCELLED"); // step 3 never runs
    }

    @Test
    void aDuplicateStepMessageDoesNotSendASecondText() throws Exception {
        minutesAfterDue(15);
        awaitTexts(1);

        // RabbitMQ (and the outbox) deliver at least once, so the same step can arrive again.
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, EscalationQueues.STEP_KEY,
                new EscalationMessages.EscalationStep(doseId, 1));

        assertNoNewTexts(1);
    }

    @Test
    void someoneWithoutAPhoneIsSkippedAndTheChainContinues() throws Exception {
        jdbc.update("UPDATE users SET phone = NULL WHERE id = ?", omar.id());

        minutesAfterDue(15);
        await().atMost(Duration.ofSeconds(10)).until(() -> !escalationRows().isEmpty());
        minutesAfterDue(30);
        // Wait for the rows, not the text: the fake SMS is recorded a moment before the
        // step's transaction commits.
        await().atMost(Duration.ofSeconds(10)).until(() -> escalationRows().size() == 2);

        assertThat(escalationRows()).extracting(row -> row.get("step") + " " + row.get("outcome"))
                .containsExactly("1 NO_PHONE", "2 SENT");
        assertThat(texts()).extracting(SentSms::to).containsExactly(priyaPhone);
    }

    @Test
    void theDoseDueEventGoesThroughTheOutbox() {
        await().atMost(Duration.ofSeconds(5)).until(() -> jdbc.queryForObject("""
                SELECT count(*) FROM outbox_messages
                WHERE routing_key = 'dose.due' AND (payload ->> 'doseId')::bigint = ? AND published_at IS NOT NULL
                """, Integer.class, doseId) == 1);
    }

    @Test
    void dosesThatBecameDueLongAgoDoNotStartAlerts() throws Exception {
        long medicationId = createMedication(sara, circleId, "Old-fictional");
        long oldDose = insertDose(medicationId, clock.instant().minus(Duration.ofHours(3)));

        Thread.sleep(1_000); // several scans

        assertThat(jdbc.queryForObject("SELECT escalation_started_at FROM scheduled_doses WHERE id = ?",
                Timestamp.class, oldDose)).isNull();
    }

    @Nested
    class Settings {

        @Test
        void defaultsAreFifteenThirtySixty() throws Exception {
            perform(get("/api/circles/{c}/escalation-settings", circleId), omar)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.firstAlertMinutes").value(15))
                    .andExpect(jsonPath("$.secondAlertMinutes").value(30))
                    .andExpect(jsonPath("$.adminAlertMinutes").value(60));
        }

        @Test
        void anAdminCanChangeTheTimingAndTheChainFollowsIt() throws Exception {
            perform(put("/api/circles/{c}/escalation-settings", circleId), sara,
                    Map.of("firstAlertMinutes", 5, "secondAlertMinutes", 10, "adminAlertMinutes", 20))
                    .andExpect(status().isOk());

            minutesAfterDue(5);
            awaitTexts(1);
            assertThat(texts().getFirst().to()).isEqualTo(omarPhone);
        }

        @Test
        void alertsMustBeInOrderAndOnlyAdminsCanChangeThem() throws Exception {
            perform(put("/api/circles/{c}/escalation-settings", circleId), sara,
                    Map.of("firstAlertMinutes", 30, "secondAlertMinutes", 15, "adminAlertMinutes", 60))
                    .andExpect(status().isBadRequest());
            perform(put("/api/circles/{c}/escalation-settings", circleId), sara,
                    Map.of("firstAlertMinutes", 15, "secondAlertMinutes", 30, "adminAlertMinutes", 500))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.adminAlertMinutes").exists());
            perform(put("/api/circles/{c}/escalation-settings", circleId), omar,
                    Map.of("firstAlertMinutes", 5, "secondAlertMinutes", 10, "adminAlertMinutes", 20))
                    .andExpect(status().isForbidden());
        }
    }
}
