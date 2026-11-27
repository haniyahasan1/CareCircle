package com.carecircle.circle;

import com.carecircle.AbstractIntegrationTest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Circles, invites, roles and the escalation chain, end to end through HTTP. */
class CircleMembershipIT extends AbstractIntegrationTest {

    /** Milestone 2 "done when": two users join the same circle with different roles, and a VIEWER can't log doses. */
    @Test
    void caregiverAndViewerJoinTheSameCircleAndOnlyTheViewerIsBlockedFromLoggingDoses() throws Exception {
        TestUser admin = registerUser("Sara");
        long circleId = createCircle(admin, "Grandma Rose");
        TestUser caregiver = joinCircle(admin, circleId, "Omar", "CAREGIVER");
        TestUser viewer = joinCircle(admin, circleId, "Lena", "VIEWER");

        perform(get("/api/circles/{id}/members", circleId), viewer)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name").value(contains("Sara", "Omar", "Lena")))
                .andExpect(jsonPath("$[*].role").value(contains("ADMIN", "CAREGIVER", "VIEWER")))
                .andExpect(jsonPath("$[0].escalationOrder").value(1))
                .andExpect(jsonPath("$[1].escalationOrder").value(2))
                .andExpect(jsonPath("$[2].escalationOrder").value(nullValue()));

        long dose = createDueDose(admin, circleId);
        perform(post("/api/doses/{id}/administer", dose), viewer)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("You don't have permission to log doses"));
        perform(post("/api/doses/{id}/administer", dose), caregiver)
                .andExpect(status().isOk());
    }

    @Test
    void creatorBecomesAdminAndCirclesListOnlyShowsMyCircles() throws Exception {
        TestUser sara = registerUser("Sara");
        TestUser omar = registerUser("Omar");
        long sarasCircle = createCircle(sara, "Grandma Rose");
        createCircle(omar, "Uncle Ted");

        perform(get("/api/circles"), sara)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(sarasCircle))
                .andExpect(jsonPath("$[0].recipientName").value("Grandma Rose"))
                .andExpect(jsonPath("$[0].recipientTimezone").value("America/Toronto"))
                .andExpect(jsonPath("$[0].myRole").value("ADMIN"));
    }

    @Test
    void circleNeedsAValidTimeZone() throws Exception {
        TestUser sara = registerUser("Sara");

        perform(post("/api/circles"), sara, Map.of("recipientName", "Grandma Rose", "recipientTimezone", "Mars/Olympus"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.recipientTimezone").exists());
    }

    @Nested
    class Invites {

        @Test
        void anyoneWithTheLinkCanPreviewTheInvite() throws Exception {
            TestUser sara = registerUser("Sara");
            long circleId = createCircle(sara, "Grandma Rose");
            String token = createInviteToken(sara, circleId, "omar@example.com", "CAREGIVER");

            mvc.perform(get("/api/invites/{token}", token)) // no login needed
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.recipientName").value("Grandma Rose"))
                    .andExpect(jsonPath("$.invitedByName").value("Sara"))
                    .andExpect(jsonPath("$.email").value("omar@example.com"))
                    .andExpect(jsonPath("$.role").value("CAREGIVER"))
                    .andExpect(jsonPath("$.status").value("PENDING"));
        }

        @Test
        void unknownTokenIsNotFound() throws Exception {
            mvc.perform(get("/api/invites/{token}", "made-up-token")).andExpect(status().isNotFound());
        }

        @Test
        void inviteExpiresAfter72Hours() throws Exception {
            TestUser sara = registerUser("Sara");
            long circleId = createCircle(sara, "Grandma Rose");
            String token = createInviteToken(sara, circleId, uniqueEmail("omar"), "CAREGIVER");

            clock.advance(Duration.ofHours(72).plusMinutes(1));
            TestUser omar = registerUser("Omar"); // registered after the jump, so his token is fresh

            mvc.perform(get("/api/invites/{token}", token)).andExpect(jsonPath("$.status").value("EXPIRED"));
            perform(post("/api/invites/{token}/accept", token), omar).andExpect(status().isGone());
        }

        @Test
        void inviteIsStillValidJustBefore72Hours() throws Exception {
            TestUser sara = registerUser("Sara");
            long circleId = createCircle(sara, "Grandma Rose");
            String email = uniqueEmail("omar");
            String token = createInviteToken(sara, circleId, email, "CAREGIVER");

            clock.advance(Duration.ofHours(71).plusMinutes(59));
            TestUser omar = registerUser("Omar", email);

            perform(post("/api/invites/{token}/accept", token), omar).andExpect(status().isOk());
        }

        @Test
        void inviteCanOnlyBeUsedOnce() throws Exception {
            TestUser sara = registerUser("Sara");
            long circleId = createCircle(sara, "Grandma Rose");
            TestUser omar = registerUser("Omar");
            String token = createInviteToken(sara, circleId, omar.email(), "CAREGIVER");

            perform(post("/api/invites/{token}/accept", token), omar).andExpect(status().isOk());
            perform(post("/api/invites/{token}/accept", token), omar)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail").value("This invite has already been used"));
        }

        @Test
        void onlyTheInvitedEmailCanAccept() throws Exception {
            TestUser sara = registerUser("Sara");
            long circleId = createCircle(sara, "Grandma Rose");
            String token = createInviteToken(sara, circleId, uniqueEmail("omar"), "CAREGIVER");
            TestUser stranger = registerUser("Stranger");

            perform(post("/api/invites/{token}/accept", token), stranger).andExpect(status().isForbidden());
        }

        @Test
        void cannotInviteSomeoneWhoIsAlreadyAMember() throws Exception {
            TestUser sara = registerUser("Sara");
            long circleId = createCircle(sara, "Grandma Rose");
            TestUser omar = joinCircle(sara, circleId, "Omar", "CAREGIVER");

            perform(post("/api/circles/{id}/invites", circleId), sara, Map.of("email", omar.email(), "role", "VIEWER"))
                    .andExpect(status().isConflict());
        }

        @Test
        void pendingListShowsOnlyUnusedUnexpiredInvites() throws Exception {
            TestUser sara = registerUser("Sara");
            long circleId = createCircle(sara, "Grandma Rose");
            joinCircle(sara, circleId, "Omar", "CAREGIVER");             // accepted
            createInviteToken(sara, circleId, "lena@example.com", "VIEWER"); // pending

            perform(get("/api/circles/{id}/invites", circleId), sara)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].email").value("lena@example.com"))
                    .andExpect(jsonPath("$[0].role").value("VIEWER"));
        }
    }

    @Nested
    class RolesAndEscalationChain {

        @Test
        void adminCanReorderTheChain() throws Exception {
            TestUser sara = registerUser("Sara");
            long circleId = createCircle(sara, "Grandma Rose");
            TestUser omar = joinCircle(sara, circleId, "Omar", "CAREGIVER");
            TestUser priya = joinCircle(sara, circleId, "Priya", "CAREGIVER");

            perform(put("/api/circles/{id}/escalation-order", circleId), sara,
                    Map.of("userIds", List.of(priya.id(), sara.id(), omar.id())))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[*].name").value(contains("Priya", "Sara", "Omar")))
                    .andExpect(jsonPath("$[*].escalationOrder").value(contains(1, 2, 3)));
        }

        @Test
        void reorderMustListEveryChainMemberExactlyOnce() throws Exception {
            TestUser sara = registerUser("Sara");
            long circleId = createCircle(sara, "Grandma Rose");
            TestUser omar = joinCircle(sara, circleId, "Omar", "CAREGIVER");
            TestUser lena = joinCircle(sara, circleId, "Lena", "VIEWER");

            // missing Omar
            perform(put("/api/circles/{id}/escalation-order", circleId), sara, Map.of("userIds", List.of(sara.id())))
                    .andExpect(status().isBadRequest());
            // includes a viewer
            perform(put("/api/circles/{id}/escalation-order", circleId), sara,
                    Map.of("userIds", List.of(sara.id(), omar.id(), lena.id())))
                    .andExpect(status().isBadRequest());
            // duplicate
            perform(put("/api/circles/{id}/escalation-order", circleId), sara,
                    Map.of("userIds", List.of(sara.id(), sara.id())))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void demotingToViewerLeavesTheChainAndPromotingJoinsTheEnd() throws Exception {
            TestUser sara = registerUser("Sara");
            long circleId = createCircle(sara, "Grandma Rose");
            TestUser omar = joinCircle(sara, circleId, "Omar", "CAREGIVER");
            joinCircle(sara, circleId, "Priya", "CAREGIVER");

            perform(patch("/api/circles/{id}/members/{userId}", circleId, omar.id()), sara, Map.of("role", "VIEWER"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.escalationOrder").value(nullValue()));
            perform(get("/api/circles/{id}/members", circleId), sara)
                    .andExpect(jsonPath("$[*].name").value(contains("Sara", "Priya", "Omar")))
                    .andExpect(jsonPath("$[1].escalationOrder").value(2)); // Priya moved up from 3 to 2

            perform(patch("/api/circles/{id}/members/{userId}", circleId, omar.id()), sara, Map.of("role", "CAREGIVER"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.escalationOrder").value(3));
        }

        @Test
        void circleAlwaysKeepsAtLeastOneAdmin() throws Exception {
            TestUser sara = registerUser("Sara");
            long circleId = createCircle(sara, "Grandma Rose");
            TestUser omar = joinCircle(sara, circleId, "Omar", "CAREGIVER");

            perform(patch("/api/circles/{id}/members/{userId}", circleId, sara.id()), sara, Map.of("role", "CAREGIVER"))
                    .andExpect(status().isConflict());
            perform(delete("/api/circles/{id}/members/{userId}", circleId, sara.id()), sara)
                    .andExpect(status().isConflict());

            // Once Omar is also an admin, Sara can step down.
            perform(patch("/api/circles/{id}/members/{userId}", circleId, omar.id()), sara, Map.of("role", "ADMIN"))
                    .andExpect(status().isOk());
            perform(patch("/api/circles/{id}/members/{userId}", circleId, sara.id()), sara, Map.of("role", "CAREGIVER"))
                    .andExpect(status().isOk());
        }

        @Test
        void removingAMemberClosesTheGapInTheChain() throws Exception {
            TestUser sara = registerUser("Sara");
            long circleId = createCircle(sara, "Grandma Rose");
            TestUser omar = joinCircle(sara, circleId, "Omar", "CAREGIVER");
            joinCircle(sara, circleId, "Priya", "CAREGIVER");

            perform(delete("/api/circles/{id}/members/{userId}", circleId, omar.id()), sara)
                    .andExpect(status().isNoContent());

            perform(get("/api/circles/{id}/members", circleId), sara)
                    .andExpect(jsonPath("$[*].name").value(contains("Sara", "Priya")))
                    .andExpect(jsonPath("$[*].escalationOrder").value(contains(1, 2)));
            // and Omar has lost access
            perform(get("/api/circles/{id}", circleId), omar).andExpect(status().isForbidden());
        }
    }
}
