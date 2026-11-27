package com.carecircle.dose;

import com.carecircle.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Map;
import java.util.stream.Stream;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Who may give or skip a dose: admins and caregivers (LOG_DOSES), nobody else.
 * Every call gets a fresh due dose, so earlier calls can't affect later ones.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DoseAuthorizationIT extends AbstractIntegrationTest {

    enum Caller { ADMIN, CAREGIVER, VIEWER, NON_MEMBER, ANONYMOUS }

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

    Stream<Arguments> cases() {
        return Stream.of("administer", "skip").flatMap(action -> Stream.of(
                Arguments.of(action, Caller.ADMIN, 200),
                Arguments.of(action, Caller.CAREGIVER, 200),
                Arguments.of(action, Caller.VIEWER, 403),
                Arguments.of(action, Caller.NON_MEMBER, 403),
                Arguments.of(action, Caller.ANONYMOUS, 401)));
    }

    @ParameterizedTest(name = "{0} as {1} -> {2}")
    @MethodSource("cases")
    void onlyAdminsAndCaregiversCanLogDoses(String action, Caller caller, int expectedStatus) throws Exception {
        long doseId = createDueDose(admin, circleId);
        Object body = action.equals("skip") ? Map.of("reason", "Refused") : null;

        perform(post("/api/doses/{id}/" + action, doseId), userFor(caller), body)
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
