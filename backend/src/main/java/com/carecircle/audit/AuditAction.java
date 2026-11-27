package com.carecircle.audit;

/** Every kind of action recorded in the audit log. Stored by name, so never rename one. */
public enum AuditAction {
    CIRCLE_CREATED,
    INVITE_CREATED,
    INVITE_ACCEPTED,
    MEMBER_ROLE_CHANGED,
    MEMBER_REMOVED,
    ESCALATION_ORDER_CHANGED,
    MEDICATION_CREATED,
    MEDICATION_UPDATED,
    MEDICATION_STOPPED,
    SCHEDULE_CREATED,
    SCHEDULE_UPDATED,
    SCHEDULE_DELETED,
    DOSE_GIVEN,
    DOSE_SKIPPED,
    ESCALATION_SETTINGS_CHANGED,
    /** Recorded by the system (no actor) when a missed-dose text goes out. */
    ESCALATION_ALERT_SENT,
    NOTE_ADDED,
    /** Recorded by the system (no actor) when a refill reminder goes out. */
    REFILL_REMINDER_SENT
}
