package com.carecircle.demo;

import com.carecircle.AbstractIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The demo data, created at startup when enabled (its own Spring context and containers). */
@TestPropertySource(properties = "carecircle.demo.enabled=true")
class DemoDataSeederIT extends AbstractIntegrationTest {

    @Autowired
    DemoDataSeeder seeder;

    @Test
    void createsALoginableDemoCircleWithAMonthOfHistoryOnlyOnce() throws Exception {
        perform(get("/api/demo"), null)
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.email").value(DemoAccounts.SARA_EMAIL));
        JsonNode login = json(perform(post("/api/auth/login"), null,
                Map.of("email", DemoAccounts.SARA_EMAIL, "password", DemoAccounts.PASSWORD)).andExpect(status().isOk()));
        TestUser sara = new TestUser(login.at("/user/id").asLong(), "Sara Demo", DemoAccounts.SARA_EMAIL,
                DemoAccounts.PASSWORD, login.get("accessToken").asText(), login.get("refreshToken").asText());

        JsonNode circles = json(perform(get("/api/circles"), sara));
        assertThat(circles).hasSize(1);
        long circleId = circles.at("/0/id").asLong();
        assertThat(json(perform(get("/api/circles/{c}/members", circleId), sara))).hasSize(4);

        JsonNode report = json(perform(get("/api/circles/{c}/report", circleId), sara));
        assertThat(report.at("/totals/scheduled").asLong()).isGreaterThan(50);
        assertThat(report.at("/totals/givenLate").asLong()).isPositive();
        assertThat(report.at("/totals/adherencePercent").asInt()).isBetween(70, 99);

        JsonNode refills = json(perform(get("/api/circles/{c}/refills", circleId), sara));
        assertThat(refills.get(0).get("name").asText()).isEqualTo("Calmazine");
        assertThat(refills.get(0).get("needsRefill").asBoolean()).isTrue();

        // Running it again (e.g. the next restart) adds nothing.
        seeder.seed();
        assertThat(json(perform(get("/api/circles"), sara))).hasSize(1);
    }
}
