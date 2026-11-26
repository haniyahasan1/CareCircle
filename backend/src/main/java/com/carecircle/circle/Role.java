package com.carecircle.circle;

import java.util.EnumSet;
import java.util.Set;

import static com.carecircle.circle.CirclePermission.LOG_DOSES;
import static com.carecircle.circle.CirclePermission.VIEW_CIRCLE;
import static com.carecircle.circle.CirclePermission.WRITE_NOTES;

/**
 * A member's role within one circle. The same person can be ADMIN in one circle and VIEWER
 * in another. This enum is the single source of truth for what each role may do.
 */
public enum Role {
    /** Full control, including MANAGE_MEDICATIONS and MANAGE_MEMBERS. */
    ADMIN(EnumSet.allOf(CirclePermission.class)),
    /** Day-to-day care: log doses and write handoff notes. */
    CAREGIVER(EnumSet.of(VIEW_CIRCLE, LOG_DOSES, WRITE_NOTES)),
    /** Read only, e.g. a sibling who lives far away and wants to stay informed. */
    VIEWER(EnumSet.of(VIEW_CIRCLE));

    private final Set<CirclePermission> permissions;

    Role(Set<CirclePermission> permissions) {
        this.permissions = permissions;
    }

    public boolean can(CirclePermission permission) {
        return permissions.contains(permission);
    }

    /**
     * Only people who can actually log a dose are contacted when one is missed, so only they
     * take a position in the escalation chain.
     */
    public boolean isInEscalationChain() {
        return can(LOG_DOSES);
    }
}
