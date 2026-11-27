package com.carecircle.audit;

import com.carecircle.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Every action in a circle leaves an audit event, attributed to the person who did it. */
class AuditLogIT extends AbstractIntegrationTest {

    @Autowired
    AuditEventRepository auditEvents;

    @Autowired
    AuditLog auditLog;

    @Test
    void recordsEveryKindOfChangeInOrder() throws Exception {
        TestUser sara = registerUser("Sara");
        long circleId = createCircle(sara, "Grandma Rose");
        TestUser omar = joinCircle(sara, circleId, "Omar", "CAREGIVER");           // invite + accept
        TestUser lena = joinCircle(sara, circleId, "Lena", "CAREGIVER");
        perform(put("/api/circles/{c}/escalation-order", circleId), sara,
                Map.of("userIds", List.of(omar.id(), sara.id(), lena.id()))).andExpect(status().isOk());
        perform(patch("/api/circles/{c}/members/{u}", circleId, lena.id()), sara, Map.of("role", "VIEWER"))
                .andExpect(status().isOk());
        perform(delete("/api/circles/{c}/members/{u}", circleId, lena.id()), sara).andExpect(status().isNoContent());
        long medicationId = createMedication(sara, circleId, "Fictionalol");
        perform(put("/api/circles/{c}/medications/{m}", circleId, medicationId), sara, medicationBody("Fictionalol"))
                .andExpect(status().isOk());
        long scheduleId = createSchedule(sara, medicationId, List.of("08:00"), EVERY_DAY, null).get("id").asLong();
        perform(put("/api/medications/{m}/schedules/{s}", medicationId, scheduleId), sara,
                scheduleBody(List.of("09:00"), EVERY_DAY, omar.id())).andExpect(status().isOk());
        perform(delete("/api/medications/{m}/schedules/{s}", medicationId, scheduleId), sara)
                .andExpect(status().isNoContent());
        perform(post("/api/doses/{id}/administer", insertDose(medicationId, clock.instant())), omar)
                .andExpect(status().isOk());
        perform(post("/api/doses/{id}/skip", insertDose(medicationId, clock.instant())), omar,
                Map.of("reason", "Refused")).andExpect(status().isOk());
        perform(delete("/api/circles/{c}/medications/{m}", circleId, medicationId), sara)
                .andExpect(status().isNoContent());

        List<AuditEvent> events = auditEvents.findByCircleIdOrderByIdAsc(circleId);

        assertThat(events).extracting(AuditEvent::getAction).containsExactly(
                AuditAction.CIRCLE_CREATED,
                AuditAction.INVITE_CREATED, AuditAction.INVITE_ACCEPTED,
                AuditAction.INVITE_CREATED, AuditAction.INVITE_ACCEPTED,
                AuditAction.ESCALATION_ORDER_CHANGED,
                AuditAction.MEMBER_ROLE_CHANGED,
                AuditAction.MEMBER_REMOVED,
                AuditAction.MEDICATION_CREATED, AuditAction.MEDICATION_UPDATED,
                AuditAction.SCHEDULE_CREATED, AuditAction.SCHEDULE_UPDATED, AuditAction.SCHEDULE_DELETED,
                AuditAction.DOSE_GIVEN, AuditAction.DOSE_SKIPPED,
                AuditAction.MEDICATION_STOPPED);
        // Who did it: the invitee accepts their own invite, the caregiver logs doses.
        assertThat(events.get(2).getActorId()).isEqualTo(omar.id());
        assertThat(events.get(13).getActorId()).isEqualTo(omar.id());
        assertThat(events.get(6).getDetails()).containsEntry("from", "CAREGIVER").containsEntry("to", "VIEWER");
        assertThat(events.get(14).getDetails()).containsEntry("reason", "Refused");
    }

    @Test
    void canOnlyBeWrittenAsPartOfAnotherChange() {
        // Propagation.MANDATORY: called outside a transaction, it refuses instead of saving alone.
        assertThatThrownBy(() -> auditLog.record(1L, 1L, AuditAction.DOSE_GIVEN, Map.of()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }
}
