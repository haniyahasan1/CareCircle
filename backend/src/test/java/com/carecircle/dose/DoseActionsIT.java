package com.carecircle.dose;

import com.carecircle.AbstractIntegrationTest;
import com.carecircle.common.idempotency.IdempotencyKeys;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Giving and skipping doses through the API. Each test starts at Monday 2027-01-04, 8:04am in
 * Toronto, with Sara (admin) and Omar (caregiver) and an 8:00am dose that is now due.
 */
class DoseActionsIT extends AbstractIntegrationTest {

    private static final Instant EIGHT_AM = Instant.parse("2027-01-04T13:00:00Z");
    private static final Instant EIGHT_OH_FOUR = Instant.parse("2027-01-04T13:04:00Z");

    @Autowired
    IdempotencyKeys idempotencyKeys;

    private TestUser sara;
    private TestUser omar;
    private long circleId;
    private long medicationId;
    private long doseId;

    @BeforeEach
    void anEightAmDoseThatIsDue() throws Exception {
        clock.travelTo(EIGHT_OH_FOUR);
        sara = registerUser("Sara");
        circleId = createCircle(sara, "Grandma Rose");
        omar = joinCircle(sara, circleId, "Omar", "CAREGIVER");
        medicationId = createMedication(sara, circleId, "Fictionalol"); // 30 pills, 1 per dose
        doseId = insertDose(medicationId, EIGHT_AM);
    }

    private MockHttpServletRequestBuilder administer(long dose, String idempotencyKey) {
        var request = post("/api/doses/{id}/administer", dose);
        return idempotencyKey == null ? request : request.header("Idempotency-Key", idempotencyKey);
    }

    private int pillsRemaining() {
        return jdbc.queryForObject("select pills_remaining from medications where id = ?", Integer.class,
                medicationId);
    }

    private List<String> auditActions() {
        return jdbc.queryForList("select action from audit_events where circle_id = ? order by id", String.class,
                circleId);
    }

    @Nested
    class Administer {

        @Test
        void recordsWhoAndWhenTakesPillsAndWritesAnAuditEvent() throws Exception {
            perform(administer(doseId, null), sara)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("GIVEN"))
                    .andExpect(jsonPath("$.administeredBy.name").value("Sara"))
                    .andExpect(jsonPath("$.pillsRemaining").value(29));

            assertThat(pillsRemaining()).isEqualTo(29);
            assertThat(auditActions()).endsWith("DOSE_GIVEN");
            JsonNode item = json(perform(get("/api/circles/{c}/timeline", circleId).param("date", "2027-01-04"), omar))
                    .at("/items/0");
            assertThat(item.get("status").asText()).isEqualTo("GIVEN");
            assertThat(item.at("/administeredBy/name").asText()).isEqualTo("Sara");
        }

        @Test
        void aSecondAttemptGets409SayingWhoGaveItAndWhen() throws Exception {
            perform(administer(doseId, null), sara).andExpect(status().isOk());

            perform(administer(doseId, null), omar)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail").value("Already given by Sara at 8:04 AM"))
                    .andExpect(jsonPath("$.doseStatus").value("GIVEN"))
                    .andExpect(jsonPath("$.administeredBy.name").value("Sara"))
                    .andExpect(jsonPath("$.administeredAt").exists());

            assertThat(pillsRemaining()).isEqualTo(29); // only one dose's worth
        }

        @Test
        void sayingWhichDayWhenItWasntToday() throws Exception {
            perform(administer(doseId, null), sara).andExpect(status().isOk());
            clock.travelTo(EIGHT_OH_FOUR.plus(Duration.ofDays(1)));

            perform(administer(doseId, null), login(omar))
                    .andExpect(jsonPath("$.detail").value("Already given by Sara at 8:04 AM on Jan 4"));
        }

        @Test
        void cannotBeGivenMoreThan30MinutesEarly() throws Exception {
            long tonight = insertDose(medicationId, Instant.parse("2027-01-05T01:00:00Z")); // 8:00pm

            perform(administer(tonight, null), sara)
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.detail").value(
                            "This dose isn't due until 8:00 PM. It can be marked as given from 30 minutes before."));
        }

        @Test
        void aMissedDoseCanStillBeRecordedAsGiven() throws Exception {
            clock.travelTo(EIGHT_AM.plus(Duration.ofHours(3)));

            perform(administer(doseId, null), login(sara)).andExpect(status().isOk());
        }

        @Test
        void thePillCountNeverGoesBelowZero() throws Exception {
            jdbc.update("update medications set pills_remaining = 1, pills_per_dose = 2 where id = ?", medicationId);

            perform(administer(doseId, null), sara).andExpect(jsonPath("$.pillsRemaining").value(0));
        }

        @Test
        void anUnknownDoseIsNotFound() throws Exception {
            perform(administer(999_999_999L, null), sara).andExpect(status().isNotFound());
        }
    }

    @Nested
    class IdempotencyKey {

        @Test
        void aRetryWithTheSameKeyReturnsTheOriginalResult() throws Exception {
            String first = perform(administer(doseId, "tap-1"), sara)
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

            String retry = perform(administer(doseId, "tap-1"), sara)
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

            assertThat(retry).isEqualTo(first);
            assertThat(pillsRemaining()).isEqualTo(29); // the retry didn't take pills again
            assertThat(auditActions()).filteredOn("DOSE_GIVEN"::equals).hasSize(1);
        }

        @Test
        void withoutTheSameKeyARepeatIsA409() throws Exception {
            perform(administer(doseId, "tap-1"), sara).andExpect(status().isOk());

            perform(administer(doseId, "tap-2"), sara).andExpect(status().isConflict());
        }

        @Test
        void keysBelongToOneUser() throws Exception {
            perform(administer(doseId, "same-key"), sara).andExpect(status().isOk());

            // Omar's app happens to send the same key: it's his own key, so no replay of Sara's result.
            perform(administer(doseId, "same-key"), omar).andExpect(status().isConflict());
        }

        @Test
        void reusingAKeyForADifferentDoseIsRejected() throws Exception {
            long otherDose = insertDose(medicationId, EIGHT_AM.plusSeconds(60));
            perform(administer(doseId, "tap-1"), sara).andExpect(status().isOk());

            perform(administer(otherDose, "tap-1"), sara).andExpect(status().isUnprocessableEntity());
        }

        @Test
        void aFailedRequestDoesNotUseUpTheKey() throws Exception {
            long tonight = insertDose(medicationId, Instant.parse("2027-01-05T01:00:00Z"));
            perform(administer(tonight, "tap-1"), sara).andExpect(status().isUnprocessableEntity()); // too early

            clock.travelTo(Instant.parse("2027-01-05T01:00:00Z"));
            perform(administer(tonight, "tap-1"), login(sara)).andExpect(status().isOk());
        }

        @Test
        void keysAreForgottenAfterADay() throws Exception {
            perform(administer(doseId, "tap-1"), sara).andExpect(status().isOk());

            clock.travelTo(EIGHT_OH_FOUR.plus(Duration.ofHours(25)));
            idempotencyKeys.deleteExpired(); // what the daily cleanup job runs

            assertThat(jdbc.queryForObject("select count(*) from idempotency_keys where user_id = ?", Integer.class,
                    sara.id())).isZero();
        }
    }

    @Nested
    class Skip {

        private Map<String, Object> reason(String reason) {
            Map<String, Object> body = new HashMap<>();
            body.put("reason", reason);
            return body;
        }

        @Test
        void recordsTheReasonWithoutTakingPills() throws Exception {
            perform(post("/api/doses/{id}/skip", doseId), omar, reason("Refused"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("SKIPPED"))
                    .andExpect(jsonPath("$.skipReason").value("Refused"))
                    .andExpect(jsonPath("$.administeredBy.name").value("Omar"));

            assertThat(pillsRemaining()).isEqualTo(30);
            assertThat(auditActions()).endsWith("DOSE_SKIPPED");
            JsonNode item = json(perform(get("/api/circles/{c}/timeline", circleId).param("date", "2027-01-04"), sara))
                    .at("/items/0");
            assertThat(item.get("status").asText()).isEqualTo("SKIPPED");
            assertThat(item.get("skipReason").asText()).isEqualTo("Refused");
        }

        @Test
        void aSkippedDoseCantThenBeGiven() throws Exception {
            perform(post("/api/doses/{id}/skip", doseId), omar, reason("Doctor paused it")).andExpect(status().isOk());

            perform(administer(doseId, null), sara)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail").value("Already skipped by Omar at 8:04 AM (Doctor paused it)"));
        }

        @Test
        void aReasonIsRequired() throws Exception {
            perform(post("/api/doses/{id}/skip", doseId), omar, reason("  "))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.reason").exists());
        }

        @Test
        void anUpcomingDoseCanBeSkippedInAdvance() throws Exception {
            long tonight = insertDose(medicationId, Instant.parse("2027-01-05T01:00:00Z"));

            perform(post("/api/doses/{id}/skip", tonight), sara, reason("Doctor paused it")).andExpect(status().isOk());
        }
    }

    /** The database refuses to rewrite history, even when the application is bypassed. */
    @Nested
    class DatabaseGuards {

        @Test
        void aGivenDoseCannotBeChangedOrDeletedWithPlainSql() throws Exception {
            perform(administer(doseId, null), sara).andExpect(status().isOk());

            assertThatThrownBy(() -> jdbc.update(
                    "update scheduled_doses set status = 'PENDING', administered_by = null, administered_at = null "
                            + "where id = ?", doseId))
                    .isInstanceOf(DataAccessException.class)
                    .hasMessageContaining("cannot be changed");
            assertThatThrownBy(() -> jdbc.update("delete from scheduled_doses where id = ?", doseId))
                    .isInstanceOf(DataAccessException.class)
                    .hasMessageContaining("cannot be deleted");
        }

        @Test
        void aGivenDoseMustSayWhoGaveIt() {
            assertThatThrownBy(() -> jdbc.update("update scheduled_doses set status = 'GIVEN' where id = ?", doseId))
                    .isInstanceOf(DataAccessException.class)
                    .hasMessageContaining("ck_scheduled_doses_handled_has_who_and_when");
        }

        @Test
        void deletingAScheduleKeepsItsGivenDoses() throws Exception {
            long scheduleId = createSchedule(sara, medicationId, List.of("20:00"), EVERY_DAY, null).get("id").asLong();
            long tonight = jdbc.queryForObject(
                    "select id from scheduled_doses where schedule_id = ? order by due_at limit 1", Long.class, scheduleId);
            clock.travelTo(Instant.parse("2027-01-05T01:00:00Z"));
            TestUser saraLater = login(sara);
            perform(administer(tonight, null), saraLater).andExpect(status().isOk());

            perform(delete("/api/medications/{m}/schedules/{s}", medicationId, scheduleId), saraLater)
                    .andExpect(status().isNoContent());

            assertThat(jdbc.queryForObject("select status from scheduled_doses where id = ?", String.class, tonight))
                    .isEqualTo("GIVEN");
        }

        @Test
        void theAuditLogIsAppendOnly() {
            assertThat(auditActions()).isNotEmpty();

            assertThatThrownBy(() -> jdbc.update("update audit_events set action = 'X' where circle_id = ?", circleId))
                    .isInstanceOf(DataAccessException.class)
                    .hasStackTraceContaining("append-only");
            assertThatThrownBy(() -> jdbc.update("delete from audit_events where circle_id = ?", circleId))
                    .isInstanceOf(DataAccessException.class)
                    .hasStackTraceContaining("append-only");
        }
    }
}
