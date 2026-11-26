package com.carecircle.circle;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.carecircle.circle.CirclePermission.LOG_DOSES;
import static com.carecircle.circle.CirclePermission.MANAGE_MEDICATIONS;
import static com.carecircle.circle.CirclePermission.MANAGE_MEMBERS;
import static com.carecircle.circle.CirclePermission.VIEW_CIRCLE;
import static com.carecircle.circle.CirclePermission.WRITE_NOTES;
import static org.assertj.core.api.Assertions.assertThat;

/** The role-to-permission table from the spec: ADMIN full control, CAREGIVER log doses + notes, VIEWER read only. */
class RoleTest {

    @ParameterizedTest
    @EnumSource(CirclePermission.class)
    void adminCanDoEverything(CirclePermission permission) {
        assertThat(Role.ADMIN.can(permission)).isTrue();
    }

    @Test
    void caregiverCanViewLogDosesAndWriteNotesButNotManage() {
        assertThat(Role.CAREGIVER.can(VIEW_CIRCLE)).isTrue();
        assertThat(Role.CAREGIVER.can(LOG_DOSES)).isTrue();
        assertThat(Role.CAREGIVER.can(WRITE_NOTES)).isTrue();
        assertThat(Role.CAREGIVER.can(MANAGE_MEDICATIONS)).isFalse();
        assertThat(Role.CAREGIVER.can(MANAGE_MEMBERS)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = CirclePermission.class, names = "VIEW_CIRCLE", mode = EnumSource.Mode.EXCLUDE)
    void viewerCanOnlyView(CirclePermission permission) {
        assertThat(Role.VIEWER.can(VIEW_CIRCLE)).isTrue();
        assertThat(Role.VIEWER.can(permission)).isFalse();
    }

    @Test
    void onlyPeopleWhoCanLogDosesAreInTheEscalationChain() {
        assertThat(Role.ADMIN.isInEscalationChain()).isTrue();
        assertThat(Role.CAREGIVER.isInEscalationChain()).isTrue();
        assertThat(Role.VIEWER.isInEscalationChain()).isFalse();
    }
}
