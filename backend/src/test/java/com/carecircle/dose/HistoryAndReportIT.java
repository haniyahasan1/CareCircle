package com.carecircle.dose;

import com.carecircle.AbstractIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * History and report over a known week of doses. The doses are written straight into the table
 * with their outcomes (as if the week had happened), then the clock is set to the next Monday.
 *
 * <pre>
 *                 Jan 4 (Mon)       Jan 5             Jan 6             Jan 7
 *   Fictionalol   given on time     given 40 min late skipped           missed
 *   Calmazine     given on time     missed            -                 -
 * </pre>
 * All due at 8:00am Toronto (13:00Z). Omar gave the Fictionalol doses, Sara the Calmazine one.
 */
class HistoryAndReportIT extends AbstractIntegrationTest {

    private TestUser sara;
    private TestUser omar;
    private long circleId;
    private long fictionalol;
    private long calmazine;

    private static Instant eightAm(int day) {
        return Instant.parse(String.format("2027-01-%02dT13:00:00Z", day));
    }

    private void given(long medicationId, int day, TestUser by, int minutesLate) {
        Instant due = eightAm(day);
        jdbc.update("""
                INSERT INTO scheduled_doses (medication_id, due_at, status, administered_by, administered_at)
                VALUES (?, ?, 'GIVEN', ?, ?)""", medicationId, Timestamp.from(due), by.id(),
                Timestamp.from(due.plus(Duration.ofMinutes(minutesLate))));
    }

    @BeforeEach
    void aWeekThatHappened() throws Exception {
        sara = registerUser("Sara");
        circleId = createCircle(sara, "Grandma Rose");
        omar = joinCircle(sara, circleId, "Omar", "CAREGIVER");
        fictionalol = createMedication(sara, circleId, "Fictionalol");
        calmazine = createMedication(sara, circleId, "Calmazine");

        given(fictionalol, 4, omar, 4);
        given(fictionalol, 5, omar, 40);
        jdbc.update("""
                INSERT INTO scheduled_doses (medication_id, due_at, status, administered_by, administered_at, skip_reason)
                VALUES (?, ?, 'SKIPPED', ?, ?, 'Refused')""", fictionalol, Timestamp.from(eightAm(6)), omar.id(),
                Timestamp.from(eightAm(6)));
        insertDose(fictionalol, eightAm(7)); // never handled: missed
        given(calmazine, 4, sara, 0);
        insertDose(calmazine, eightAm(5));

        clock.travelTo(Instant.parse("2027-01-11T15:00:00Z")); // the next Monday
        sara = login(sara);
    }

    private JsonNode history(Map<String, String> params) throws Exception {
        var request = get("/api/circles/{c}/history", circleId).param("from", "2027-01-01").param("to", "2027-01-10");
        params.forEach(request::param);
        return json(perform(request, sara).andExpect(status().isOk()));
    }

    @Nested
    class History {

        @Test
        void listsEveryDoseNewestFirst() throws Exception {
            JsonNode page = history(Map.of());

            assertThat(page.get("totalItems").asLong()).isEqualTo(6);
            assertThat(page.get("items")).extracting(i -> i.get("localDate").asText() + " " + i.get("medicationName").asText()
                    + " " + i.get("status").asText())
                    .containsExactly("2027-01-07 Fictionalol MISSED", "2027-01-06 Fictionalol SKIPPED",
                            "2027-01-05 Calmazine MISSED", "2027-01-05 Fictionalol GIVEN",
                            "2027-01-04 Calmazine GIVEN", "2027-01-04 Fictionalol GIVEN");
            JsonNode lateOne = page.at("/items/3");
            assertThat(lateOne.get("minutesLate").asLong()).isEqualTo(40);
            assertThat(lateOne.at("/administeredBy/name").asText()).isEqualTo("Omar");
            assertThat(lateOne.get("localTime").asText()).isEqualTo("08:00");
            assertThat(page.at("/items/1/skipReason").asText()).isEqualTo("Refused");
        }

        @Test
        void filtersByMedicationCaregiverAndStatus() throws Exception {
            assertThat(history(Map.of("medicationId", String.valueOf(calmazine))).get("totalItems").asLong()).isEqualTo(2);
            assertThat(history(Map.of("caregiverId", String.valueOf(omar.id()))).get("totalItems").asLong()).isEqualTo(3);
            assertThat(history(Map.of("status", "MISSED")).get("items"))
                    .extracting(i -> i.get("medicationName").asText()).containsExactly("Fictionalol", "Calmazine");
            assertThat(history(Map.of("status", "GIVEN", "medicationId", String.valueOf(fictionalol)))
                    .get("totalItems").asLong()).isEqualTo(2);
        }

        @Test
        void returnsOnePageAtATime() throws Exception {
            JsonNode first = history(Map.of("size", "4"));
            JsonNode second = history(Map.of("size", "4", "page", "1"));

            assertThat(first.get("items")).hasSize(4);
            assertThat(second.get("items")).hasSize(2);
            assertThat(first.get("totalPages").asInt()).isEqualTo(2);
            assertThat(second.at("/items/1/localDate").asText()).isEqualTo("2027-01-04");
        }

        @Test
        void rejectsBadRanges() throws Exception {
            perform(get("/api/circles/{c}/history", circleId).param("from", "2027-01-10").param("to", "2027-01-01"), sara)
                    .andExpect(status().isBadRequest());
            perform(get("/api/circles/{c}/history", circleId).param("from", "2025-01-01").param("to", "2027-01-01"), sara)
                    .andExpect(status().isBadRequest());
            perform(get("/api/circles/{c}/history", circleId).param("size", "500"), sara)
                    .andExpect(status().isBadRequest());
            perform(get("/api/circles/{c}/history", circleId).param("status", "ASLEEP"), sara)
                    .andExpect(status().isBadRequest());
        }

        @Test
        void defaultsToTheLast30Days() throws Exception {
            JsonNode page = json(perform(get("/api/circles/{c}/history", circleId), sara));

            assertThat(page.get("from").asText()).isEqualTo("2026-12-13");
            assertThat(page.get("to").asText()).isEqualTo("2027-01-11");
            assertThat(page.get("totalItems").asLong()).isEqualTo(6);
        }
    }

    @Nested
    class Report {

        @Test
        void countsOnTimeLateSkippedAndMissedPerMedication() throws Exception {
            JsonNode report = json(perform(get("/api/circles/{c}/report", circleId)
                    .param("from", "2027-01-01").param("to", "2027-01-10"), sara).andExpect(status().isOk()));

            assertThat(report.get("recipientName").asText()).isEqualTo("Grandma Rose");
            assertThat(report.get("lateAfterMinutes").asInt()).isEqualTo(15);
            JsonNode calm = report.at("/medications/0");
            JsonNode fict = report.at("/medications/1");
            assertThat(calm.get("name").asText()).isEqualTo("Calmazine"); // alphabetical
            assertThat(fict.get("scheduled").asLong()).isEqualTo(4);
            assertThat(fict.get("givenOnTime").asLong()).isEqualTo(1);
            assertThat(fict.get("givenLate").asLong()).isEqualTo(1);
            assertThat(fict.get("skipped").asLong()).isEqualTo(1);
            assertThat(fict.get("missed").asLong()).isEqualTo(1);
            assertThat(fict.get("adherencePercent").asInt()).isEqualTo(50); // 2 given of 4
            assertThat(calm.get("adherencePercent").asInt()).isEqualTo(50);
            assertThat(report.at("/totals/scheduled").asLong()).isEqualTo(6);
            assertThat(report.at("/totals/adherencePercent").asInt()).isEqualTo(50); // 3 of 6
        }

        @Test
        void onTimeFollowsTheCirclesAlertTiming() throws Exception {
            // With the first alert at 60 minutes, the dose given 40 minutes late counts as on time.
            jdbc.update("update care_circles set first_alert_minutes = 60, second_alert_minutes = 90, "
                    + "admin_alert_minutes = 120 where id = ?", circleId);

            perform(get("/api/circles/{c}/report", circleId).param("from", "2027-01-01").param("to", "2027-01-10"), sara)
                    .andExpect(jsonPath("$.medications[1].givenOnTime").value(2))
                    .andExpect(jsonPath("$.medications[1].givenLate").value(0));
        }

        @Test
        void aDoseGivenEarlyIsCountedBeforeItsDueTime() throws Exception {
            // Due at 10:20am (in 20 minutes), given now at 10:00am: allowed, and on time.
            Instant soon = Instant.parse("2027-01-11T15:20:00Z");
            jdbc.update("""
                    INSERT INTO scheduled_doses (medication_id, due_at, status, administered_by, administered_at)
                    VALUES (?, ?, 'GIVEN', ?, ?)""", calmazine, Timestamp.from(soon), sara.id(),
                    Timestamp.from(clock.instant()));

            perform(get("/api/circles/{c}/report", circleId).param("from", "2027-01-11").param("to", "2027-01-11"), sara)
                    .andExpect(jsonPath("$.medications[0].givenOnTime").value(1));
            assertThat(json(perform(get("/api/circles/{c}/history", circleId)
                    .param("from", "2027-01-11").param("to", "2027-01-11"), sara)).get("totalItems").asLong())
                    .isEqualTo(1);
        }

        @Test
        void anEmptyRangeHasNoRowsAndNoPercentage() throws Exception {
            perform(get("/api/circles/{c}/report", circleId).param("from", "2026-06-01").param("to", "2026-06-30"), sara)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.medications").isEmpty())
                    .andExpect(jsonPath("$.totals.adherencePercent").doesNotExist());
        }
    }
}
