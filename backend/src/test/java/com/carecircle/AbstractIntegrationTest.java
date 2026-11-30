package com.carecircle;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base class for integration tests: the whole app, a real Postgres (Testcontainers), and a
 * controllable clock.
 *
 * <p>All subclasses share identical configuration, so Spring builds the application context
 * (and starts the container) once and reuses it for every test class. That keeps the suite fast.
 *
 * <p>Tests don't clean the database between runs. Instead each test registers users with
 * unique random emails, so tests never interfere with each other.
 *
 * <p>MockMvc sends requests through the full Spring stack (security filters, validation,
 * controllers, exception handler) without opening a real network socket.
 */
// "-" disables the nightly jobs, so they can never fire in the middle of a test; tests call
// them directly when they need them. The escalation machinery runs fast, so tests that move
// the clock see the result within a second or two.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"carecircle.doses.generation-cron=-", "carecircle.idempotency.cleanup-cron=-",
                "carecircle.refills.reminder-cron=-",
                "carecircle.outbox.poll-interval-ms=100", "carecircle.escalation.scan-interval-ms=200",
                "carecircle.escalation.max-wait-hop=1s",
                // Every test request comes from 127.0.0.1; LoginRateLimitIT tests the IP limit separately.
                "carecircle.rate-limit.login.max-attempts-per-ip=100000"})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestClockConfiguration.class})
public abstract class AbstractIntegrationTest {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected MutableClock clock;

    @Autowired
    protected JdbcTemplate jdbc;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    /** A registered user plus the tokens they got at registration. */
    public record TestUser(long id, String name, String email, String password,
                              String accessToken, String refreshToken) {
    }

    protected static final String PASSWORD = "correct-horse-battery";

    protected static String uniqueEmail(String name) {
        return name.toLowerCase().replace(' ', '.') + "+" + UUID.randomUUID().toString().substring(0, 8)
                + "@example.com";
    }

    protected TestUser registerUser(String name) throws Exception {
        return registerUser(name, uniqueEmail(name));
    }

    protected TestUser registerUser(String name, String email) throws Exception {
        JsonNode body = json(perform(post("/api/auth/register"), null,
                Map.of("name", name, "email", email, "password", PASSWORD))
                .andExpect(status().isCreated()));
        return new TestUser(body.at("/user/id").asLong(), name, email, PASSWORD,
                body.get("accessToken").asText(), body.get("refreshToken").asText());
    }

    /**
     * Logs in again and returns the user with fresh tokens. Needed after moving the clock
     * forward more than 15 minutes, because the old access token has then expired.
     */
    protected TestUser login(TestUser user) throws Exception {
        JsonNode body = json(perform(post("/api/auth/login"), null,
                Map.of("email", user.email(), "password", user.password()))
                .andExpect(status().isOk()));
        return new TestUser(user.id(), user.name(), user.email(), user.password(),
                body.get("accessToken").asText(), body.get("refreshToken").asText());
    }

    /** Registers a user with a mobile number (for escalation texts). */
    protected TestUser registerUserWithPhone(String name, String phone) throws Exception {
        String email = uniqueEmail(name);
        JsonNode body = json(perform(post("/api/auth/register"), null,
                Map.of("name", name, "email", email, "password", PASSWORD, "phone", phone))
                .andExpect(status().isCreated()));
        return new TestUser(body.at("/user/id").asLong(), name, email, PASSWORD,
                body.get("accessToken").asText(), body.get("refreshToken").asText());
    }

    /** A fictional, unique-per-test phone number in the +1 555 range. */
    protected static String fakePhone() {
        return "+1555" + String.format("%07d", (long) (Math.random() * 10_000_000));
    }

    /** Sends a request as {@code user} (or anonymously if null), with an optional JSON body. */
    protected ResultActions perform(MockHttpServletRequestBuilder request, TestUser user, Object body)
            throws Exception {
        if (user != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken());
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    protected ResultActions perform(MockHttpServletRequestBuilder request, TestUser user) throws Exception {
        return perform(request, user, null);
    }

    protected JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    protected long createCircle(TestUser admin, String recipientName) throws Exception {
        JsonNode circle = json(perform(post("/api/circles"), admin,
                Map.of("recipientName", recipientName, "recipientTimezone", "America/Toronto"))
                .andExpect(status().isCreated()));
        return circle.get("id").asLong();
    }

    /** Creates an invite and returns the raw token from the end of the invite link. */
    protected String createInviteToken(TestUser admin, long circleId, String email, String role) throws Exception {
        JsonNode invite = json(perform(post("/api/circles/{id}/invites", circleId), admin,
                Map.of("email", email, "role", role))
                .andExpect(status().isCreated()));
        String url = invite.get("inviteUrl").asText();
        return url.substring(url.lastIndexOf('/') + 1);
    }

    /** Registers a new user, invites them with {@code role}, and accepts the invite. */
    protected TestUser joinCircle(TestUser admin, long circleId, String name, String role) throws Exception {
        TestUser user = registerUser(name);
        String token = createInviteToken(admin, circleId, user.email(), role);
        perform(post("/api/invites/{token}/accept", token), user).andExpect(status().isOk());
        return user;
    }

    protected static final List<String> EVERY_DAY =
            List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY");

    /** Creates a medication with fictional details and returns its id. */
    protected long createMedication(TestUser admin, long circleId, String name) throws Exception {
        JsonNode medication = json(perform(post("/api/circles/{id}/medications", circleId), admin,
                medicationBody(name)).andExpect(status().isCreated()));
        return medication.get("id").asLong();
    }

    protected static Map<String, Object> medicationBody(String name) {
        return Map.of("name", name, "dosage", "10 mg", "instructions", "With breakfast",
                "pillsRemaining", 30, "pillsPerDose", 1);
    }

    /** Adds a schedule (times like "08:00") and returns the created schedule as JSON. */
    protected JsonNode createSchedule(TestUser admin, long medicationId, List<String> times, List<String> days,
                                      Long assignedUserId) throws Exception {
        return json(perform(post("/api/medications/{id}/schedules", medicationId), admin,
                scheduleBody(times, days, assignedUserId)).andExpect(status().isCreated()));
    }

    protected static Map<String, Object> scheduleBody(List<String> times, List<String> days, Long assignedUserId) {
        Map<String, Object> body = new LinkedHashMap<>(); // allows a null assignedUserId, unlike Map.of
        body.put("timesOfDay", times);
        body.put("daysOfWeek", days);
        body.put("assignedUserId", assignedUserId);
        return body;
    }

    /**
     * Inserts a dose of this medication due at {@code dueAt}, straight into the table (no
     * schedule needed). Tests use it to get a dose that is due right now.
     */
    protected long insertDose(long medicationId, Instant dueAt) {
        return jdbc.queryForObject(
                "INSERT INTO scheduled_doses (medication_id, due_at) VALUES (?, ?) RETURNING id",
                Long.class, medicationId, Timestamp.from(dueAt));
    }

    /** A new medication with one dose that is due now. Returns the dose id. */
    protected long createDueDose(TestUser admin, long circleId) throws Exception {
        return insertDose(createMedication(admin, circleId, "Fictionalol"), clock.instant());
    }
}
