package com.carecircle.medication;

import com.carecircle.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.Stream;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The authorization matrix for milestone 3's endpoints, in the same style as
 * CircleAuthorizationIT: every endpoint x every kind of caller.
 * Everyone in the circle can read; only admins can change medications and schedules.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MedicationAuthorizationIT extends AbstractIntegrationTest {

    enum Caller { ADMIN, CAREGIVER, VIEWER, NON_MEMBER, ANONYMOUS }

    record Endpoint(String name, Callable<MockHttpServletRequestBuilder> request, Object body,
                    int admin, int caregiver, int viewer) {

        int expectedFor(Caller caller) {
            return switch (caller) {
                case ADMIN -> admin;
                case CAREGIVER -> caregiver;
                case VIEWER -> viewer;
                case NON_MEMBER -> 403;
                case ANONYMOUS -> 401;
            };
        }
    }

    private TestUser admin;
    private TestUser caregiver;
    private TestUser viewer;
    private TestUser nonMember;
    private long circleId;
    private long medicationId;
    private long scheduleId;

    @BeforeAll
    void circleWithAMedication() throws Exception {
        admin = registerUser("Admin");
        circleId = createCircle(admin, "Grandma Rose");
        caregiver = joinCircle(admin, circleId, "Caregiver", "CAREGIVER");
        viewer = joinCircle(admin, circleId, "Viewer", "VIEWER");
        nonMember = registerUser("Outsider");
        createCircle(nonMember, "Someone Else's Dad");
        medicationId = createMedication(admin, circleId, "Fictionalol");
        scheduleId = createSchedule(admin, medicationId, List.of("08:00"), EVERY_DAY, null).get("id").asLong();
    }

    Stream<Endpoint> endpoints() {
        Object schedule = scheduleBody(List.of("08:00"), EVERY_DAY, null);
        return Stream.of(
                new Endpoint("GET medications", () -> get("/api/circles/{c}/medications", circleId), null,
                        200, 200, 200),
                new Endpoint("POST medication", () -> post("/api/circles/{c}/medications", circleId),
                        medicationBody("New-fictional"), 201, 403, 403),
                new Endpoint("GET medication",
                        () -> get("/api/circles/{c}/medications/{m}", circleId, medicationId), null, 200, 200, 200),
                new Endpoint("PUT medication",
                        () -> put("/api/circles/{c}/medications/{m}", circleId, medicationId),
                        medicationBody("Fictionalol"), 200, 403, 403),
                new Endpoint("DELETE (stop) medication",
                        () -> delete("/api/circles/{c}/medications/{m}", circleId,
                                createMedication(admin, circleId, "Doomed-fictional")),
                        null, 204, 403, 403),
                new Endpoint("GET schedules", () -> get("/api/medications/{m}/schedules", medicationId), null,
                        200, 200, 200),
                new Endpoint("POST schedule", () -> post("/api/medications/{m}/schedules", medicationId), schedule,
                        201, 403, 403),
                new Endpoint("PUT schedule",
                        () -> put("/api/medications/{m}/schedules/{s}", medicationId, scheduleId), schedule,
                        200, 403, 403),
                new Endpoint("DELETE schedule",
                        () -> delete("/api/medications/{m}/schedules/{s}", medicationId,
                                createSchedule(admin, medicationId, List.of("12:00"), EVERY_DAY, null)
                                        .get("id").asLong()),
                        null, 204, 403, 403),
                new Endpoint("GET timeline", () -> get("/api/circles/{c}/timeline", circleId), null,
                        200, 200, 200));
    }

    Stream<Arguments> cases() {
        return endpoints().flatMap(endpoint -> Stream.of(Caller.values())
                .map(caller -> Arguments.of(endpoint.name(), caller, endpoint.expectedFor(caller), endpoint)));
    }

    @ParameterizedTest(name = "{0} as {1} -> {2}")
    @MethodSource("cases")
    void enforcesRolePermissions(String name, Caller caller, int expectedStatus, Endpoint endpoint) throws Exception {
        perform(endpoint.request().call(), userFor(caller), endpoint.body())
                .andExpect(status().is(expectedStatus));
    }

    private TestUser userFor(Caller caller) {
        return switch (caller) {
            case ADMIN -> admin;
            case CAREGIVER -> caregiver;
            case VIEWER -> viewer;
            case NON_MEMBER -> nonMember;
            case ANONYMOUS -> null;
        };
    }
}
