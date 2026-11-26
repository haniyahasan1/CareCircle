package com.carecircle.circle;

import com.carecircle.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.stream.Stream;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The authorization matrix: every circle endpoint, called by every kind of user.
 *
 * <p>Each row of {@link #cases()} is one endpoint with the expected HTTP status for ADMIN,
 * CAREGIVER and VIEWER. Non-members always get 403 and anonymous callers always get 401.
 * JUnit runs one test per (endpoint, caller) pair, so a new endpoint without a permission
 * check fails a clearly named test.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) // lets @BeforeAll and @MethodSource use instance fields
class CircleAuthorizationIT extends AbstractIntegrationTest {

    enum Caller { ADMIN, CAREGIVER, VIEWER, NON_MEMBER, ANONYMOUS }

    /** Builds the request lazily, so it can create fresh data (e.g. a member to delete) per call. */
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
    private TestUser otherCaregiver; // target of role changes
    private long circleId;

    @BeforeAll
    void createCircleWithOneMemberOfEachRole() throws Exception {
        admin = registerUser("Admin");
        circleId = createCircle(admin, "Grandma Rose");
        caregiver = joinCircle(admin, circleId, "Caregiver", "CAREGIVER");
        viewer = joinCircle(admin, circleId, "Viewer", "VIEWER");
        otherCaregiver = joinCircle(admin, circleId, "Other Caregiver", "CAREGIVER");
        nonMember = registerUser("Outsider");
        createCircle(nonMember, "Someone Else's Dad"); // an admin elsewhere has no rights here
    }

    Stream<Endpoint> endpoints() {
        return Stream.of(
                new Endpoint("GET circle", () -> get("/api/circles/{id}", circleId), null, 200, 200, 200),
                new Endpoint("GET members", () -> get("/api/circles/{id}/members", circleId), null, 200, 200, 200),
                new Endpoint("PATCH member role",
                        () -> patch("/api/circles/{id}/members/{u}", circleId, otherCaregiver.id()),
                        Map.of("role", "CAREGIVER"), 200, 403, 403),
                new Endpoint("DELETE member",
                        () -> delete("/api/circles/{id}/members/{u}", circleId,
                                joinCircle(admin, circleId, "Leaving Soon", "VIEWER").id()),
                        null, 204, 403, 403),
                new Endpoint("PUT escalation order", () -> put("/api/circles/{id}/escalation-order", circleId),
                        Map.of("userIds", List.of(admin.id(), caregiver.id(), otherCaregiver.id())), 200, 403, 403),
                new Endpoint("POST invite", () -> post("/api/circles/{id}/invites", circleId),
                        Map.of("email", "new.person@example.com", "role", "VIEWER"), 201, 403, 403),
                new Endpoint("GET pending invites", () -> get("/api/circles/{id}/invites", circleId), null,
                        200, 403, 403),
                new Endpoint("log a dose (LOG_DOSES check)", () -> post(LogDoseProbeController.PATH, circleId), null,
                        204, 204, 403));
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
