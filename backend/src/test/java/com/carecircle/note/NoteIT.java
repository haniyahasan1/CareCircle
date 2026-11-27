package com.carecircle.note;

import com.carecircle.AbstractIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Handoff notes on the timeline. Starts Monday 2027-01-04, 10am Toronto. */
class NoteIT extends AbstractIntegrationTest {

    private TestUser sara;
    private TestUser omar;
    private TestUser lena;
    private long circleId;

    @BeforeEach
    void circle() throws Exception {
        clock.travelTo(Instant.parse("2027-01-04T15:00:00Z"));
        sara = registerUser("Sara");
        circleId = createCircle(sara, "Grandma Rose");
        omar = joinCircle(sara, circleId, "Omar", "CAREGIVER");
        lena = joinCircle(sara, circleId, "Lena", "VIEWER");
    }

    private JsonNode notesOn(String date, TestUser user) throws Exception {
        return json(perform(get("/api/circles/{c}/timeline", circleId).param("date", date), user)).get("notes");
    }

    @Test
    void aCaregiversNoteAppearsOnThatDaysTimeline() throws Exception {
        perform(post("/api/circles/{c}/notes", circleId), omar, Map.of("body", "  Ate less today, seemed dizzy  "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("Ate less today, seemed dizzy"))
                .andExpect(jsonPath("$.author.name").value("Omar"));

        JsonNode notes = notesOn("2027-01-04", lena); // viewers can read
        assertThat(notes).hasSize(1);
        assertThat(notes.get(0).get("body").asText()).isEqualTo("Ate less today, seemed dizzy");
        assertThat(notesOn("2027-01-05", sara)).isEmpty();
    }

    @Test
    void notesAreListedOldestFirstAndTheCacheIsRefreshed() throws Exception {
        perform(post("/api/circles/{c}/notes", circleId), omar, Map.of("body", "Morning: fine")).andExpect(status().isCreated());
        assertThat(notesOn("2027-01-04", sara)).hasSize(1); // now cached

        clock.travelTo(Instant.parse("2027-01-04T15:05:00Z"));
        perform(post("/api/circles/{c}/notes", circleId), login(sara), Map.of("body", "Took a nap"))
                .andExpect(status().isCreated());

        assertThat(notesOn("2027-01-04", login(sara))).extracting(n -> n.get("body").asText())
                .containsExactly("Morning: fine", "Took a nap");
    }

    @Test
    void aNoteBelongsToTheDayInTheRecipientsTimeZone() throws Exception {
        // 11:30pm in Toronto is already the next day in UTC.
        clock.travelTo(Instant.parse("2027-01-05T04:30:00Z"));
        perform(post("/api/circles/{c}/notes", circleId), login(omar), Map.of("body", "Settled for the night"))
                .andExpect(status().isCreated());

        clock.travelTo(Instant.parse("2027-01-05T04:31:00Z"));
        assertThat(notesOn("2027-01-04", login(sara))).hasSize(1);
    }

    @Test
    void viewersCannotWriteNotes() throws Exception {
        perform(post("/api/circles/{c}/notes", circleId), lena, Map.of("body", "Hello"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aNoteNeedsTextAndAtMost1000Characters() throws Exception {
        perform(post("/api/circles/{c}/notes", circleId), omar, Map.of("body", "   "))
                .andExpect(status().isBadRequest());
        perform(post("/api/circles/{c}/notes", circleId), omar, Map.of("body", "x".repeat(1001)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.body").exists());
    }

    @Test
    void addingANoteIsAudited() throws Exception {
        perform(post("/api/circles/{c}/notes", circleId), omar, Map.of("body", "Checked blood pressure"))
                .andExpect(status().isCreated());

        assertThat(jdbc.queryForList("select action from audit_events where circle_id = ? and actor_id = ?",
                String.class, circleId, omar.id())).contains("NOTE_ADDED");
        clock.advance(Duration.ofSeconds(1));
    }
}
