package com.carecircle.dose;

import com.carecircle.AbstractIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Generating dose rows from schedules: 7 days ahead, never duplicated, and kept in step with
 * schedule edits. Each test starts on Monday 2027-01-04 at 10:00am Toronto time.
 */
class DoseGenerationIT extends AbstractIntegrationTest {

    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");
    private static final Instant MONDAY_10AM = Instant.parse("2027-01-04T15:00:00Z");

    @Autowired
    DoseGenerator generator;

    @Autowired
    JdbcTemplate jdbc;

    private TestUser admin;
    private long medicationId;

    @BeforeEach
    void medicationTakenAt8amAnd8pm() throws Exception {
        clock.travelTo(MONDAY_10AM);
        admin = registerUser("Sara");
        long circleId = createCircle(admin, "Grandma Rose");
        medicationId = createMedication(admin, circleId, "Fictionalol");
    }

    private record DoseRow(long id, String localDateTime, String status) {
    }

    /** This medication's doses, read straight from the table, with times shown in Toronto. */
    private List<DoseRow> doses() {
        return jdbc.query("select id, due_at, status from scheduled_doses where medication_id = ? order by due_at",
                (rs, i) -> new DoseRow(rs.getLong("id"),
                        LocalDateTime.ofInstant(rs.getTimestamp("due_at").toInstant(), TORONTO).toString(),
                        rs.getString("status")),
                medicationId);
    }

    @Test
    void addingAScheduleCreatesTheNextSevenDaysOfDosesImmediately() throws Exception {
        createSchedule(admin, medicationId, List.of("08:00", "20:00"), EVERY_DAY, null);

        List<DoseRow> doses = doses();
        // Today's 8am already passed: today 8pm, then two a day through next Monday.
        assertThat(doses).hasSize(1 + 7 * 2);
        assertThat(doses.getFirst().localDateTime()).isEqualTo("2027-01-04T20:00");
        assertThat(doses.getLast().localDateTime()).isEqualTo("2027-01-11T20:00");
        assertThat(doses).allMatch(dose -> dose.status().equals("PENDING"));
    }

    @Test
    void runningTheJobTwiceCreatesNoDuplicates() throws Exception {
        createSchedule(admin, medicationId, List.of("08:00", "20:00"), EVERY_DAY, null);
        List<DoseRow> before = doses();

        generator.generateUpcoming();
        int secondRun = generator.generateUpcoming();

        assertThat(secondRun).isZero();
        assertThat(doses()).isEqualTo(before); // same rows, same ids
    }

    @Test
    void theNightlyRunExtendsTheWindowByADay() throws Exception {
        createSchedule(admin, medicationId, List.of("08:00", "20:00"), EVERY_DAY, null);

        clock.travelTo(MONDAY_10AM.plus(Duration.ofDays(1)));
        generator.generateUpcoming();

        assertThat(doses().getLast().localDateTime()).isEqualTo("2027-01-12T20:00");
        assertThat(doses()).hasSize(1 + 8 * 2);
    }

    @Test
    void editingAScheduleKeepsUnchangedDosesAndReplacesTheRest() throws Exception {
        JsonNode schedule = createSchedule(admin, medicationId, List.of("08:00", "20:00"), EVERY_DAY, null);
        Map<String, Long> idsBefore = idsByTime();

        perform(put("/api/medications/{m}/schedules/{s}", medicationId, schedule.get("id").asLong()), admin,
                scheduleBody(List.of("08:00", "21:00"), EVERY_DAY, null)).andExpect(status().isOk());

        Map<String, Long> idsAfter = idsByTime();
        assertThat(idsAfter.keySet()).noneMatch(time -> time.endsWith("T20:00"));
        assertThat(idsAfter.keySet()).filteredOn(time -> time.endsWith("T21:00")).hasSize(1 + 7);
        // The 8am doses were not deleted and recreated: same ids as before.
        idsBefore.forEach((time, id) -> {
            if (time.endsWith("T08:00")) {
                assertThat(idsAfter).containsEntry(time, id);
            }
        });
    }

    private Map<String, Long> idsByTime() {
        return doses().stream().collect(java.util.stream.Collectors.toMap(DoseRow::localDateTime, DoseRow::id));
    }

    @Test
    void deletingAScheduleRemovesItsUpcomingDoses() throws Exception {
        JsonNode schedule = createSchedule(admin, medicationId, List.of("08:00"), EVERY_DAY, null);
        assertThat(doses()).isNotEmpty();

        perform(delete("/api/medications/{m}/schedules/{s}", medicationId, schedule.get("id").asLong()), admin)
                .andExpect(status().isNoContent());

        assertThat(doses()).isEmpty();
    }

    @Test
    void dosesAlreadyDueAreNotTouchedByAnEdit() throws Exception {
        JsonNode schedule = createSchedule(admin, medicationId, List.of("20:00"), EVERY_DAY, null);
        long tonightsDose = doses().getFirst().id();

        clock.travelTo(Instant.parse("2027-01-05T01:05:00Z")); // 8:05pm: tonight's dose is due now
        perform(put("/api/medications/{m}/schedules/{s}", medicationId, schedule.get("id").asLong()), login(admin),
                scheduleBody(List.of("21:00"), EVERY_DAY, null)).andExpect(status().isOk());

        assertThat(doses().getFirst().id()).isEqualTo(tonightsDose); // still there, at 20:00
        assertThat(doses().getFirst().localDateTime()).isEqualTo("2027-01-04T20:00");
    }

    @Test
    void inactiveMedicationsAreSkippedByTheNightlyJob() throws Exception {
        createSchedule(admin, medicationId, List.of("08:00"), EVERY_DAY, null);
        long circleId = jdbc.queryForObject("select circle_id from medications where id = ?", Long.class,
                medicationId);
        perform(delete("/api/circles/{c}/medications/{m}", circleId, medicationId), admin)
                .andExpect(status().isNoContent());

        clock.travelTo(MONDAY_10AM.plus(Duration.ofDays(2)));
        generator.generateUpcoming();

        assertThat(doses()).isEmpty();
    }
}
