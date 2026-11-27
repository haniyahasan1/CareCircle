package com.carecircle.dose;

import com.carecircle.AbstractIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The timeline endpoint end to end: real Postgres, real Redis, and a clock moved to chosen
 * dates. Every circle in these tests is in America/Toronto.
 */
class TimelineIT extends AbstractIntegrationTest {

    @Autowired
    StringRedisTemplate redis;

    private JsonNode timeline(TestUser user, long circleId, String date) throws Exception {
        var request = get("/api/circles/{id}/timeline", circleId);
        if (date != null) {
            request.param("date", date);
        }
        return json(perform(request, user).andExpect(status().isOk()));
    }

    /** Milestone 3's acceptance criterion. */
    @Nested
    class EightAmStaysEightAm {

        @Test
        void acrossTheMarchDaylightSavingChange() throws Exception {
            clock.travelTo(Instant.parse("2027-03-10T17:00:00Z")); // Wednesday before the change
            TestUser admin = registerUser("Sara");
            long circleId = createCircle(admin, "Grandma Rose");
            createSchedule(admin, createMedication(admin, circleId, "Fictionalol"), List.of("08:00"), EVERY_DAY, null);

            JsonNode before = timeline(admin, circleId, "2027-03-13").at("/items/0");
            JsonNode after = timeline(admin, circleId, "2027-03-15").at("/items/0");

            assertThat(before.get("localTime").asText()).isEqualTo("08:00");
            assertThat(before.get("dueAt").asText()).isEqualTo("2027-03-13T13:00:00Z"); // EST, UTC-5
            assertThat(after.get("localTime").asText()).isEqualTo("08:00");
            assertThat(after.get("dueAt").asText()).isEqualTo("2027-03-15T12:00:00Z");  // EDT, UTC-4
        }

        @Test
        void acrossTheNovemberDaylightSavingChange() throws Exception {
            clock.travelTo(Instant.parse("2027-11-03T17:00:00Z"));
            TestUser admin = registerUser("Sara");
            long circleId = createCircle(admin, "Grandma Rose");
            createSchedule(admin, createMedication(admin, circleId, "Fictionalol"), List.of("08:00"), EVERY_DAY, null);

            JsonNode before = timeline(admin, circleId, "2027-11-06").at("/items/0");
            JsonNode after = timeline(admin, circleId, "2027-11-08").at("/items/0");

            assertThat(before.get("localTime").asText()).isEqualTo("08:00");
            assertThat(before.get("dueAt").asText()).isEqualTo("2027-11-06T12:00:00Z"); // EDT
            assertThat(after.get("localTime").asText()).isEqualTo("08:00");
            assertThat(after.get("dueAt").asText()).isEqualTo("2027-11-08T13:00:00Z");  // EST
        }
    }

    @Test
    void listsTheDaysDosesInTimeOrderWithTheAssignedCaregiver() throws Exception {
        clock.travelTo(Instant.parse("2027-01-04T10:00:00Z")); // Monday 5:00am in Toronto
        TestUser admin = registerUser("Sara");
        long circleId = createCircle(admin, "Grandma Rose");
        TestUser omar = joinCircle(admin, circleId, "Omar", "CAREGIVER");
        createSchedule(admin, createMedication(admin, circleId, "Zeta-fictional"), List.of("20:00", "08:00"),
                EVERY_DAY, omar.id());
        createSchedule(admin, createMedication(admin, circleId, "Alpha-fictional"), List.of("12:30"),
                EVERY_DAY, null);

        JsonNode body = timeline(omar, circleId, null); // no date: today where Grandma lives

        assertThat(body.get("date").asText()).isEqualTo("2027-01-04");
        assertThat(body.get("timezone").asText()).isEqualTo("America/Toronto");
        assertThat(body.get("items")).extracting(item -> item.get("localTime").asText() + " "
                        + item.get("medicationName").asText())
                .containsExactly("08:00 Zeta-fictional", "12:30 Alpha-fictional", "20:00 Zeta-fictional");
        JsonNode first = body.at("/items/0");
        assertThat(first.at("/assignedTo/name").asText()).isEqualTo("Omar");
        assertThat(first.get("dosage").asText()).isEqualTo("10 mg");
        assertThat(first.get("status").asText()).isEqualTo("UPCOMING");
        assertThat(body.at("/items/1/assignedTo").isNull()).isTrue();
    }

    @Test
    void statusMovesFromUpcomingToDueToLateToMissedAsTimePasses() throws Exception {
        clock.travelTo(Instant.parse("2027-01-05T14:00:00Z")); // 9:00am in Toronto
        TestUser admin = registerUser("Sara");
        long circleId = createCircle(admin, "Grandma Rose");
        createSchedule(admin, createMedication(admin, circleId, "Fictionalol"), List.of("11:00"), EVERY_DAY, null);
        // The 11:00 dose is at 16:00Z.

        assertThat(statusAt(admin, circleId, "2027-01-05T14:00:00Z")).isEqualTo("UPCOMING");
        assertThat(statusAt(admin, circleId, "2027-01-05T15:45:00Z")).isEqualTo("DUE");
        assertThat(statusAt(admin, circleId, "2027-01-05T16:20:00Z")).isEqualTo("LATE");
        assertThat(statusAt(admin, circleId, "2027-01-05T17:01:00Z")).isEqualTo("MISSED");
    }

    private String statusAt(TestUser user, long circleId, String moment) throws Exception {
        clock.travelTo(Instant.parse(moment));
        // Also proves the cache holds facts, not statuses: the same cached entry gives a new status.
        return timeline(login(user), circleId, "2027-01-05").at("/items/0/status").asText();
    }

    @Test
    void anEmptyDayHasNoItems() throws Exception {
        TestUser admin = registerUser("Sara");
        long circleId = createCircle(admin, "Grandma Rose");

        assertThat(timeline(admin, circleId, "2030-01-01").get("items")).isEmpty();
    }

    @Test
    void rejectsAMalformedDate() throws Exception {
        TestUser admin = registerUser("Sara");
        long circleId = createCircle(admin, "Grandma Rose");

        perform(get("/api/circles/{id}/timeline", circleId).param("date", "27/11/2026"), admin)
                .andExpect(status().isBadRequest());
    }

    @Nested
    class RedisCache {

        /** 5:00am in Toronto, so today's 8am and 8pm doses are still ahead. */
        @org.junit.jupiter.api.BeforeEach
        void earlyMorning() {
            clock.travelTo(Instant.parse("2027-01-04T10:00:00Z"));
        }

        @Test
        void readsAreServedFromTheCache() throws Exception {
            TestUser admin = registerUser("Sara");
            long circleId = createCircle(admin, "Grandma Rose");
            createSchedule(admin, createMedication(admin, circleId, "Fictionalol"), List.of("08:00"), EVERY_DAY,
                    null);
            String date = timeline(admin, circleId, null).get("date").asText(); // first read fills the cache
            String key = TimelineCache.key(circleId);
            assertThat(redis.opsForHash().hasKey(key, date)).isTrue();

            // Tamper with the cached copy. If the next read shows the change, it came from Redis.
            String cached = (String) redis.opsForHash().get(key, date);
            redis.opsForHash().put(key, date, cached.replace("Fictionalol", "From-the-cache"));

            assertThat(timeline(admin, circleId, date).toString()).contains("From-the-cache");
        }

        @Test
        void editingAMedicationClearsTheCircleCache() throws Exception {
            TestUser admin = registerUser("Sara");
            long circleId = createCircle(admin, "Grandma Rose");
            long medicationId = createMedication(admin, circleId, "Fictionalol");
            createSchedule(admin, medicationId, List.of("08:00", "20:00"), EVERY_DAY, null);
            timeline(admin, circleId, null);
            assertThat(redis.hasKey(TimelineCache.key(circleId))).isTrue();

            perform(put("/api/circles/{c}/medications/{m}", circleId, medicationId), admin,
                    medicationBody("Renamed-fictional")).andExpect(status().isOk());

            assertThat(redis.hasKey(TimelineCache.key(circleId))).isFalse();
            assertThat(timeline(admin, circleId, null).toString())
                    .contains("Renamed-fictional").doesNotContain("Fictionalol");
        }

        @Test
        void stoppingAMedicationRemovesItsUpcomingDosesFromTheTimeline() throws Exception {
            clock.travelTo(Instant.parse("2027-01-04T10:00:00Z")); // 5:00am in Toronto
            TestUser admin = registerUser("Sara");
            long circleId = createCircle(admin, "Grandma Rose");
            long medicationId = createMedication(admin, circleId, "Fictionalol");
            createSchedule(admin, medicationId, List.of("08:00"), EVERY_DAY, null);
            assertThat(timeline(admin, circleId, null).get("items")).hasSize(1);

            perform(delete("/api/circles/{c}/medications/{m}", circleId, medicationId), admin)
                    .andExpect(status().isNoContent());

            assertThat(timeline(admin, circleId, null).get("items")).isEmpty();
        }

        @Test
        void removingTheAssignedCaregiverUpdatesTheCachedTimeline() throws Exception {
            TestUser admin = registerUser("Sara");
            long circleId = createCircle(admin, "Grandma Rose");
            TestUser omar = joinCircle(admin, circleId, "Omar", "CAREGIVER");
            createSchedule(admin, createMedication(admin, circleId, "Fictionalol"), List.of("23:59"), EVERY_DAY,
                    omar.id());
            String date = timeline(admin, circleId, null).get("date").asText();
            // Tomorrow's dose always exists, whatever time the test runs.
            String tomorrow = java.time.LocalDate.parse(date).plusDays(1).toString();
            assertThat(timeline(admin, circleId, tomorrow).at("/items/0/assignedTo/name").asText()).isEqualTo("Omar");

            perform(patch("/api/circles/{c}/members/{u}", circleId, omar.id()), admin, Map.of("role", "VIEWER"))
                    .andExpect(status().isOk());

            assertThat(timeline(admin, circleId, tomorrow).at("/items/0/assignedTo").isNull()).isTrue();
        }
    }
}
