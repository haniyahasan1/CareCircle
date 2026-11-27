package com.carecircle.note;

import com.carecircle.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;
import java.util.concurrent.Callable;
import java.util.stream.Stream;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who may use milestone 6 and 7 endpoints: every endpoint x every kind of caller. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RecordsAuthorizationIT extends AbstractIntegrationTest {

    enum Caller { ADMIN, CAREGIVER, VIEWER, NON_MEMBER, ANONYMOUS }

    record Endpoint(String name, Callable<MockHttpServletRequestBuilder> request, Object body,
                    int admin, int caregiver, int viewer) {
    }

    private TestUser admin;
    private TestUser caregiver;
    private TestUser viewer;
    private TestUser nonMember;
    private long circleId;

    @BeforeAll
    void circleWithOneMemberOfEachRole() throws Exception {
        admin = registerUser("Admin");
        circleId = createCircle(admin, "Grandma Rose");
        caregiver = joinCircle(admin, circleId, "Caregiver", "CAREGIVER");
        viewer = joinCircle(admin, circleId, "Viewer", "VIEWER");
        nonMember = registerUser("Outsider");
        createCircle(nonMember, "Someone Else's Dad");
    }

    Stream<Endpoint> endpoints() {
        Map<String, Integer> timing = Map.of("firstAlertMinutes", 15, "secondAlertMinutes", 30, "adminAlertMinutes", 60);
        return Stream.of(
                new Endpoint("GET refills", () -> get("/api/circles/{c}/refills", circleId), null, 200, 200, 200),
                new Endpoint("POST note", () -> post("/api/circles/{c}/notes", circleId), Map.of("body", "All fine"),
                        201, 201, 403),
                new Endpoint("GET history", () -> get("/api/circles/{c}/history", circleId), null, 200, 200, 200),
                new Endpoint("GET report", () -> get("/api/circles/{c}/report", circleId), null, 200, 200, 200),
                new Endpoint("GET escalation settings", () -> get("/api/circles/{c}/escalation-settings", circleId),
                        null, 200, 200, 200),
                new Endpoint("PUT escalation settings", () -> put("/api/circles/{c}/escalation-settings", circleId),
                        timing, 200, 403, 403));
    }

    Stream<Arguments> cases() {
        return endpoints().flatMap(endpoint -> Stream.of(Caller.values()).map(caller -> Arguments.of(
                endpoint.name(), caller, switch (caller) {
                    case ADMIN -> endpoint.admin();
                    case CAREGIVER -> endpoint.caregiver();
                    case VIEWER -> endpoint.viewer();
                    case NON_MEMBER -> 403;
                    case ANONYMOUS -> 401;
                }, endpoint)));
    }

    @ParameterizedTest(name = "{0} as {1} -> {2}")
    @MethodSource("cases")
    void enforcesRolePermissions(String name, Caller caller, int expectedStatus, Endpoint endpoint) throws Exception {
        TestUser user = switch (caller) {
            case ADMIN -> admin;
            case CAREGIVER -> caregiver;
            case VIEWER -> viewer;
            case NON_MEMBER -> nonMember;
            case ANONYMOUS -> null;
        };
        perform(endpoint.request().call(), user, endpoint.body()).andExpect(status().is(expectedStatus));
    }
}
