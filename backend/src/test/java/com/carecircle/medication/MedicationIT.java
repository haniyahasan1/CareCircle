package com.carecircle.medication;

import com.carecircle.AbstractIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Medication and schedule CRUD with validation. (Who may call what: MedicationAuthorizationIT.) */
class MedicationIT extends AbstractIntegrationTest {

    private TestUser admin;
    private long circleId;

    @BeforeEach
    void circleWithAnAdmin() throws Exception {
        admin = registerUser("Sara");
        circleId = createCircle(admin, "Grandma Rose");
    }

    private Map<String, Object> medicationWith(String field, Object value) {
        Map<String, Object> body = new HashMap<>(medicationBody("Fictionalol"));
        body.put(field, value);
        return body;
    }

    @Nested
    class Medications {

        @Test
        void createThenReadBack() throws Exception {
            long id = createMedication(admin, circleId, "  Fictionalol  ");

            perform(get("/api/circles/{c}/medications/{m}", circleId, id), admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Fictionalol")) // trimmed
                    .andExpect(jsonPath("$.dosage").value("10 mg"))
                    .andExpect(jsonPath("$.instructions").value("With breakfast"))
                    .andExpect(jsonPath("$.pillsRemaining").value(30))
                    .andExpect(jsonPath("$.pillsPerDose").value(1))
                    .andExpect(jsonPath("$.active").value(true))
                    .andExpect(jsonPath("$.schedules").isEmpty());
        }

        @Test
        void listIsAlphabeticalWithSchedulesIncluded() throws Exception {
            long zeta = createMedication(admin, circleId, "Zeta-fictional");
            createMedication(admin, circleId, "Alpha-fictional");
            createSchedule(admin, zeta, List.of("20:00", "08:00", "08:00"), List.of("FRIDAY", "MONDAY"), null);

            JsonNode list = json(perform(get("/api/circles/{c}/medications", circleId), admin)
                    .andExpect(status().isOk()));

            assertThat(list).extracting(m -> m.get("name").asText()).containsExactly("Alpha-fictional", "Zeta-fictional");
            JsonNode schedule = list.at("/1/schedules/0");
            // Stored tidy: sorted, duplicates removed, days in calendar order.
            assertThat(schedule.get("timesOfDay").toString()).isEqualTo("[\"08:00\",\"20:00\"]");
            assertThat(schedule.get("daysOfWeek").toString()).isEqualTo("[\"MONDAY\",\"FRIDAY\"]");
        }

        @Test
        void update() throws Exception {
            long id = createMedication(admin, circleId, "Fictionalol");

            perform(put("/api/circles/{c}/medications/{m}", circleId, id), admin,
                    medicationWith("pillsRemaining", 12))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pillsRemaining").value(12));
        }

        @Test
        void validationErrorsNameTheField() throws Exception {
            perform(post("/api/circles/{c}/medications", circleId), admin, medicationWith("name", " "))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.name").exists());
            perform(post("/api/circles/{c}/medications", circleId), admin, medicationWith("pillsRemaining", -1))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.pillsRemaining").exists());
            perform(post("/api/circles/{c}/medications", circleId), admin, medicationWith("pillsPerDose", 0))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.pillsPerDose").exists());
            perform(post("/api/circles/{c}/medications", circleId), admin, medicationWith("dosage", "x".repeat(51)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.dosage").exists());
        }

        @Test
        void stoppingHidesItFromTheListButKeepsIt() throws Exception {
            long id = createMedication(admin, circleId, "Fictionalol");

            perform(delete("/api/circles/{c}/medications/{m}", circleId, id), admin).andExpect(status().isNoContent());
            perform(delete("/api/circles/{c}/medications/{m}", circleId, id), admin)
                    .andExpect(status().isNoContent()); // stopping twice is fine

            perform(get("/api/circles/{c}/medications", circleId), admin).andExpect(jsonPath("$").isEmpty());
            perform(get("/api/circles/{c}/medications/{m}", circleId, id), admin)
                    .andExpect(jsonPath("$.active").value(false));
            perform(put("/api/circles/{c}/medications/{m}", circleId, id), admin, medicationBody("Fictionalol"))
                    .andExpect(status().isConflict());
            perform(post("/api/medications/{m}/schedules", id), admin, scheduleBody(List.of("08:00"), EVERY_DAY, null))
                    .andExpect(status().isConflict());
        }

        @Test
        void aMedicationFromAnotherCircleIsNotFound() throws Exception {
            TestUser otherAdmin = registerUser("Priya");
            long otherCircle = createCircle(otherAdmin, "Uncle Ben");
            long theirMedication = createMedication(otherAdmin, otherCircle, "Fictionalol");

            // Sara is an admin of her own circle, but the medication belongs to Priya's.
            perform(get("/api/circles/{c}/medications/{m}", circleId, theirMedication), admin)
                    .andExpect(status().isNotFound());
            perform(put("/api/circles/{c}/medications/{m}", circleId, theirMedication), admin,
                    medicationBody("Hacked")).andExpect(status().isNotFound());
        }
    }

    @Nested
    class Schedules {

        private long medicationId;

        @BeforeEach
        void medication() throws Exception {
            medicationId = createMedication(admin, circleId, "Fictionalol");
        }

        @Test
        void createWithAnAssignedCaregiver() throws Exception {
            TestUser omar = joinCircle(admin, circleId, "Omar", "CAREGIVER");

            JsonNode schedule = createSchedule(admin, medicationId, List.of("08:00:45"), List.of("SUNDAY"), omar.id());

            assertThat(schedule.get("timesOfDay").toString()).isEqualTo("[\"08:00\"]"); // seconds dropped
            assertThat(schedule.at("/assignedTo/name").asText()).isEqualTo("Omar");
            assertThat(schedule.get("medicationId").asLong()).isEqualTo(medicationId);
        }

        @Test
        void updateAndDelete() throws Exception {
            long scheduleId = createSchedule(admin, medicationId, List.of("08:00"), EVERY_DAY, null).get("id").asLong();

            perform(put("/api/medications/{m}/schedules/{s}", medicationId, scheduleId), admin,
                    scheduleBody(List.of("09:15"), List.of("SATURDAY"), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.timesOfDay[0]").value("09:15"))
                    .andExpect(jsonPath("$.daysOfWeek[0]").value("SATURDAY"));

            perform(delete("/api/medications/{m}/schedules/{s}", medicationId, scheduleId), admin)
                    .andExpect(status().isNoContent());
            perform(get("/api/medications/{m}/schedules", medicationId), admin).andExpect(jsonPath("$").isEmpty());
        }

        @Test
        void validation() throws Exception {
            perform(post("/api/medications/{m}/schedules", medicationId), admin,
                    scheduleBody(List.of(), EVERY_DAY, null))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.timesOfDay").exists());
            perform(post("/api/medications/{m}/schedules", medicationId), admin,
                    scheduleBody(List.of("08:00"), List.of(), null))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.daysOfWeek").exists());
            perform(post("/api/medications/{m}/schedules", medicationId), admin,
                    scheduleBody(List.of("25:00"), EVERY_DAY, null))
                    .andExpect(status().isBadRequest()); // not a time at all
            perform(post("/api/medications/{m}/schedules", medicationId), admin,
                    scheduleBody(List.of("08:00"), List.of("FUNDAY"), null))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void onlyAdminsAndCaregiversOfThisCircleCanBeAssigned() throws Exception {
            TestUser viewer = joinCircle(admin, circleId, "Lena", "VIEWER");
            TestUser stranger = registerUser("Stranger");

            perform(post("/api/medications/{m}/schedules", medicationId), admin,
                    scheduleBody(List.of("08:00"), EVERY_DAY, viewer.id())).andExpect(status().isBadRequest());
            perform(post("/api/medications/{m}/schedules", medicationId), admin,
                    scheduleBody(List.of("08:00"), EVERY_DAY, stranger.id())).andExpect(status().isBadRequest());
            perform(post("/api/medications/{m}/schedules", medicationId), admin,
                    scheduleBody(List.of("08:00"), EVERY_DAY, admin.id())).andExpect(status().isCreated());
        }

        @Test
        void unknownIdsAreNotFound() throws Exception {
            long otherMedication = createMedication(admin, circleId, "Other-fictional");
            long scheduleId = createSchedule(admin, medicationId, List.of("08:00"), EVERY_DAY, null).get("id").asLong();

            perform(get("/api/medications/{m}/schedules", 999_999_999L), admin).andExpect(status().isNotFound());
            // The schedule exists, but not under this medication.
            perform(delete("/api/medications/{m}/schedules/{s}", otherMedication, scheduleId), admin)
                    .andExpect(status().isNotFound());
        }

        @Test
        void aCaregiverWhoLeavesTheChainIsUnassigned() throws Exception {
            TestUser omar = joinCircle(admin, circleId, "Omar", "CAREGIVER");
            TestUser priya = joinCircle(admin, circleId, "Priya", "CAREGIVER");
            createSchedule(admin, medicationId, List.of("08:00"), EVERY_DAY, omar.id());
            createSchedule(admin, medicationId, List.of("20:00"), EVERY_DAY, priya.id());

            perform(patch("/api/circles/{c}/members/{u}", circleId, omar.id()), admin, Map.of("role", "VIEWER"))
                    .andExpect(status().isOk());
            perform(delete("/api/circles/{c}/members/{u}", circleId, priya.id()), admin)
                    .andExpect(status().isNoContent());

            JsonNode schedules = json(perform(get("/api/medications/{m}/schedules", medicationId), admin));
            assertThat(schedules).allMatch(schedule -> schedule.get("assignedTo").isNull());
        }
    }
}
