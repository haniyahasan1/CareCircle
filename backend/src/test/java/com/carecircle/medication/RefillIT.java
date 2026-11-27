package com.carecircle.medication;

import com.carecircle.AbstractIntegrationTest;
import com.carecircle.notification.FakeNotifier;
import com.carecircle.notification.Notifier;
import com.carecircle.notification.RefillReminderJob;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Refill predictions through the API, and the daily reminder texts. Starts Monday 2027-01-04, 10am Toronto. */
class RefillIT extends AbstractIntegrationTest {

    private static final Instant MONDAY_10AM = Instant.parse("2027-01-04T15:00:00Z");

    @Autowired
    RefillReminderJob reminderJob;

    @Autowired
    Notifier notifier;

    private TestUser sara;
    private String saraPhone;
    private long circleId;
    private long medicationId;

    @BeforeEach
    void onceADayAt8pm() throws Exception {
        clock.travelTo(MONDAY_10AM);
        saraPhone = fakePhone();
        sara = registerUserWithPhone("Sara", saraPhone);
        circleId = createCircle(sara, "Grandma Rose");
        medicationId = createMedication(sara, circleId, "Fictionalol"); // 30 pills, 1 per dose
        createSchedule(sara, medicationId, List.of("20:00"), EVERY_DAY, null);
    }

    private JsonNode refill() throws Exception {
        return json(perform(get("/api/circles/{c}/refills", circleId), sara).andExpect(status().isOk())).get(0);
    }

    private void setPills(int pills) throws Exception {
        Map<String, Object> body = new HashMap<>(medicationBody("Fictionalol"));
        body.put("pillsRemaining", pills);
        perform(put("/api/circles/{c}/medications/{m}", circleId, medicationId), sara, body).andExpect(status().isOk());
    }

    private List<FakeNotifier.SentSms> texts() {
        return ((FakeNotifier) notifier).sentTo(saraPhone);
    }

    @Test
    void predictsTheRunOutDate() throws Exception {
        JsonNode refill = refill();

        // 30 doses: tonight (Jan 4) through Feb 2. The first dose without a pill is Feb 3.
        assertThat(refill.get("runsOutOn").asText()).isEqualTo("2027-02-03");
        assertThat(refill.get("daysLeft").asInt()).isEqualTo(30);
        assertThat(refill.get("dosesPerWeek").asInt()).isEqualTo(7);
        assertThat(refill.get("needsRefill").asBoolean()).isFalse();
    }

    @Test
    void remindsTheAdminsOnceWhenAWeekIsLeft() throws Exception {
        setPills(30);
        reminderJob.sendReminders();
        assertThat(texts()).isEmpty(); // a month left: no reminder yet

        setPills(6); // tonight + 5 more nights: runs out Sunday, in 6 days
        assertThat(refill().get("needsRefill").asBoolean()).isTrue();
        reminderJob.sendReminders();
        reminderJob.sendReminders(); // the next day's run must not repeat it

        assertThat(texts()).hasSize(1);
        assertThat(texts().getFirst().message())
                .isEqualTo("CareCircle: Grandma Rose's Fictionalol (10 mg) will run out around Sun, Jan 10. "
                        + "Only 6 pills left. Please arrange a refill.");
    }

    @Test
    void aRestockThatRunsLowAgainGetsANewReminder() throws Exception {
        setPills(6);
        reminderJob.sendReminders();

        setPills(5); // a different run-out date (Saturday)
        reminderJob.sendReminders();

        assertThat(texts()).hasSize(2);
    }

    @Test
    void pillsGivenMoveTheDateEarlier() throws Exception {
        clock.travelTo(Instant.parse("2027-01-05T01:00:00Z")); // tonight at 8pm
        long tonight = jdbc.queryForObject("select id from scheduled_doses where medication_id = ? order by due_at limit 1",
                Long.class, medicationId);
        TestUser saraNow = login(sara);
        perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/doses/{id}/administer", tonight), saraNow).andExpect(status().isOk());

        // 29 pills left, starting tomorrow: Jan 5 .. Feb 2, then Feb 3 runs out. Same date: the
        // pill for tonight was used tonight, as planned.
        JsonNode refill = json(perform(get("/api/circles/{c}/refills", circleId), saraNow)).get(0);
        assertThat(refill.get("pillsRemaining").asInt()).isEqualTo(29);
        assertThat(refill.get("runsOutOn").asText()).isEqualTo("2027-02-03");
    }

    @Test
    void aMedicationWithoutScheduleNeverRunsOut() throws Exception {
        createMedication(sara, circleId, "As-needed-fictional");

        JsonNode list = json(perform(get("/api/circles/{c}/refills", circleId), sara));

        assertThat(list).extracting(r -> r.get("name").asText()).containsExactly("Fictionalol", "As-needed-fictional");
        assertThat(list.get(1).get("runsOutOn").isNull()).isTrue();
    }

    @Test
    void timeMovesTheDaysLeft() throws Exception {
        clock.travelTo(MONDAY_10AM.plus(Duration.ofDays(3)));
        // No doses were given (nobody pressed the button), so the count is still 30.
        JsonNode refill = json(perform(get("/api/circles/{c}/refills", circleId), login(sara))).get(0);
        assertThat(refill.get("runsOutOn").asText()).isEqualTo("2027-02-06");
    }
}
