package com.carecircle.dose;

import com.carecircle.AbstractIntegrationTest;
import com.carecircle.auth.AccessTokenService;
import com.carecircle.auth.User;
import com.carecircle.auth.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Milestone 4's acceptance test: 100 caregivers mark the same dose as given at the same moment.
 * Exactly one succeeds, the other 99 get 409, and the pill count drops by exactly one dose.
 *
 * <p>Uses real HTTP requests to the running server (not MockMvc), each on its own thread, all
 * released at once by a latch. That's genuine concurrency through Tomcat, the connection pool,
 * and Postgres row locks: the same path real phones would take.
 */
class DoseConcurrencyIT extends AbstractIntegrationTest {

    private static final int CAREGIVERS = 100;
    private static final int PILLS_PER_DOSE = 2;

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    AccessTokenService accessTokens;

    private final HttpClient http = HttpClient.newHttpClient();

    private long circleId;
    private long medicationId;
    private long doseId;

    @BeforeEach
    void aDueDoseInACircleOf100Caregivers() throws Exception {
        TestUser admin = registerUser("Sara");
        circleId = createCircle(admin, "Grandma Rose");
        Map<String, Object> medication = new HashMap<>(medicationBody("Fictionalol"));
        medication.put("pillsPerDose", PILLS_PER_DOSE);
        medicationId = json(perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/circles/{id}/medications", circleId), admin, medication)).get("id").asLong();
        doseId = insertDose(medicationId, clock.instant());
    }

    /**
     * Creates caregivers directly in the database (registering 100 people through the API
     * would hash 100 passwords with BCrypt and send 300 requests) and returns an access token
     * for each.
     */
    private List<String> caregiverTokens(int count) {
        String password = "not-used-in-this-test";
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long userId = jdbc.queryForObject(
                    "insert into users (name, email, password_hash) values (?, ?, ?) returning id", Long.class,
                    "Caregiver " + (i + 1), uniqueEmail("caregiver"), password);
            jdbc.update("insert into memberships (user_id, circle_id, role, escalation_order) values (?, ?, 'CAREGIVER', ?)",
                    userId, circleId, i + 2);
            User user = users.findById(userId).orElseThrow();
            tokens.add(accessTokens.issue(user).token());
        }
        return tokens;
    }

    private record Result(int status, JsonNode body) {
    }

    /** Sends all requests at the same moment and waits for every answer. */
    private List<Result> sendAllAtOnce(List<HttpRequest> requests) throws Exception {
        CountDownLatch startingGun = new CountDownLatch(1);
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Result>> futures = new ArrayList<>();
            for (HttpRequest request : requests) {
                Callable<Result> call = () -> {
                    startingGun.await(); // every thread waits here until all are ready
                    HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                    return new Result(response.statusCode(), objectMapper.readTree(response.body()));
                };
                futures.add(threads.submit(call));
            }
            startingGun.countDown(); // go!
            List<Result> results = new ArrayList<>();
            for (Future<Result> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }

    private HttpRequest administer(String token, String idempotencyKey) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/doses/" + doseId + "/administer"))
                .header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", idempotencyKey)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
    }

    private int pillsRemaining() {
        return jdbc.queryForObject("select pills_remaining from medications where id = ?", Integer.class, medicationId);
    }

    private int givenAuditEvents() {
        return jdbc.queryForObject(
                "select count(*) from audit_events where action = 'DOSE_GIVEN' and (details ->> 'doseId')::bigint = ?",
                Integer.class, doseId);
    }

    @Test
    void oneHundredCaregiversAtOnceExactlyOneSucceeds() throws Exception {
        List<HttpRequest> requests = caregiverTokens(CAREGIVERS).stream()
                .map(token -> administer(token, UUID.randomUUID().toString()))
                .toList();

        List<Result> results = sendAllAtOnce(requests);

        List<Result> successes = results.stream().filter(r -> r.status() == 200).toList();
        List<Result> conflicts = results.stream().filter(r -> r.status() == 409).toList();
        assertThat(successes).hasSize(1);
        assertThat(conflicts).hasSize(CAREGIVERS - 1);

        // Every loser is told who won, and when.
        String winner = successes.getFirst().body().at("/administeredBy/name").asText();
        assertThat(conflicts).allSatisfy(conflict -> {
            assertThat(conflict.body().get("detail").asText()).startsWith("Already given by " + winner + " at ");
            assertThat(conflict.body().at("/administeredBy/name").asText()).isEqualTo(winner);
        });

        assertThat(pillsRemaining()).isEqualTo(30 - PILLS_PER_DOSE); // dropped by exactly one dose
        assertThat(givenAuditEvents()).isEqualTo(1);
        Map<String, Object> dose = jdbc.queryForMap(
                "select d.status, d.version, u.name from scheduled_doses d join users u on u.id = d.administered_by "
                        + "where d.id = ?", doseId);
        assertThat(dose).containsEntry("status", "GIVEN").containsEntry("version", 1L).containsEntry("name", winner);
    }

    @Test
    void theSameTapRetried20TimesAtOnceIsRecordedOnce() throws Exception {
        // One caregiver, one tap, and a flaky connection that sends it 20 times in parallel.
        String token = caregiverTokens(1).getFirst();
        String key = UUID.randomUUID().toString();
        List<HttpRequest> requests = IntStream.range(0, 20).mapToObj(i -> administer(token, key)).toList();

        List<Result> results = sendAllAtOnce(requests);

        // All 20 get the same success: the duplicates waited for the first and replayed its answer.
        assertThat(results).allSatisfy(result -> assertThat(result.status()).isEqualTo(200));
        assertThat(results.stream().map(r -> r.body().toString()).distinct()).hasSize(1);
        assertThat(pillsRemaining()).isEqualTo(30 - PILLS_PER_DOSE);
        assertThat(givenAuditEvents()).isEqualTo(1);
    }
}
