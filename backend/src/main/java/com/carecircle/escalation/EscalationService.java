package com.carecircle.escalation;

import com.carecircle.audit.AuditAction;
import com.carecircle.audit.AuditLog;
import com.carecircle.circle.CareCircle;
import com.carecircle.circle.MembershipRepository;
import com.carecircle.common.outbox.Outbox;
import com.carecircle.dose.ScheduledDose;
import com.carecircle.dose.ScheduledDoseRepository;
import com.carecircle.dose.TimelineChanges;
import com.carecircle.escalation.RecipientPicker.ChainMember;
import com.carecircle.medication.Medication;
import com.carecircle.notification.Notifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Runs one escalation step for one dose. Called by {@link EscalationListener} every time a step
 * message arrives, which may be early (it then waits again) or more than once (duplicates are
 * ignored).
 *
 * <pre>
 *   too early?               -> WAIT until the step's time
 *   dose given / skipped?    -> record CANCELLED, stop the chain
 *   hours too late?          -> record EXPIRED, stop the chain
 *   otherwise                -> claim the step, text the right person, queue the next step
 * </pre>
 */
@Service
class EscalationService {

    private static final Logger log = LoggerFactory.getLogger(EscalationService.class);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    static final int LAST_STEP = 3;

    /** What the listener should do next with the message. */
    sealed interface StepResult {
        record Done() implements StepResult {
        }

        record WaitUntil(Instant time) implements StepResult {
        }
    }

    private static final StepResult DONE = new StepResult.Done();

    private final ScheduledDoseRepository doses;
    private final MembershipRepository memberships;
    private final JdbcTemplate jdbc;
    private final Notifier notifier;
    private final Outbox outbox;
    private final AuditLog auditLog;
    private final TimelineChanges timelineChanges;
    private final EscalationProperties properties;
    private final Clock clock;

    EscalationService(ScheduledDoseRepository doses, MembershipRepository memberships, JdbcTemplate jdbc,
                      Notifier notifier, Outbox outbox, AuditLog auditLog, TimelineChanges timelineChanges,
                      EscalationProperties properties, Clock clock) {
        this.doses = doses;
        this.memberships = memberships;
        this.jdbc = jdbc;
        this.notifier = notifier;
        this.outbox = outbox;
        this.auditLog = auditLog;
        this.timelineChanges = timelineChanges;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public StepResult runStep(Long doseId, int step) {
        ScheduledDose dose = doses.findById(doseId).orElse(null);
        if (dose == null) {
            return DONE; // the dose no longer exists: nothing to chase
        }
        Medication medication = dose.getMedication();
        CareCircle circle = medication.getCircle();
        Instant now = clock.instant();

        if (now.isBefore(dose.getDueAt())) {
            // The dose isn't due after all (only happens if the clock is moved back, e.g. in
            // tests). Forget this chain; the scanner starts a new one when the dose is due.
            jdbc.update("UPDATE scheduled_doses SET escalation_started_at = NULL WHERE id = ? AND status = 'PENDING'",
                    doseId);
            return DONE;
        }
        Instant stepTime = dose.getDueAt().plus(circle.escalationTiming().delayOfStep(step));
        if (now.isBefore(stepTime)) {
            return new StepResult.WaitUntil(stepTime);
        }

        // "Each step first checks whether the dose has been handled. If it has, it stops."
        if (!dose.isPending() || !medication.isActive()) {
            record(doseId, step, null, Outcome.CANCELLED, now);
            timelineChanges.timelineChanged(circle.getId());
            return DONE; // no next step is queued: the chain ends here
        }
        if (now.isAfter(stepTime.plus(properties.expireAfter()))) {
            record(doseId, step, null, Outcome.EXPIRED, now);
            return DONE;
        }

        Optional<ChainMember> recipient = pickRecipient(dose, circle, step);
        Outcome outcome = recipient.isEmpty() ? Outcome.NO_RECIPIENT
                : recipient.get().phone() == null ? Outcome.NO_PHONE
                : Outcome.SENT;
        Long recipientId = recipient.map(ChainMember::userId).orElse(null);

        // Claim the step BEFORE texting. The unique (dose_id, step) constraint means a duplicate
        // delivery of this message finds the row already there and stops: no second text.
        if (!record(doseId, step, recipientId, outcome, now)) {
            return DONE;
        }
        if (outcome == Outcome.SENT && !send(recipient.get(), alertText(dose, circle, step))) {
            jdbc.update("UPDATE escalations SET outcome = 'FAILED', sent_at = NULL WHERE dose_id = ? AND step = ?",
                    doseId, step);
            outcome = Outcome.FAILED;
        }
        if (outcome == Outcome.SENT) {
            auditLog.record(circle.getId(), null, AuditAction.ESCALATION_ALERT_SENT,
                    Map.of("doseId", doseId, "step", step, "notifiedUserId", recipientId));
        }

        // Queue the next step through the outbox: it commits together with this step's record,
        // so the chain can't silently stop if the app crashes right here.
        if (step < LAST_STEP) {
            outbox.enqueue(EscalationQueues.STEP_KEY, new EscalationMessages.EscalationStep(doseId, step + 1));
        }
        timelineChanges.timelineChanged(circle.getId()); // timelines show "text sent to Omar"
        return DONE;
    }

    private Optional<ChainMember> pickRecipient(ScheduledDose dose, CareCircle circle, int step) {
        List<ChainMember> chain = memberships.findEscalationChainWithUser(circle.getId()).stream()
                .map(m -> new ChainMember(m.getUser().getId(), m.getUser().getName(), m.getUser().getPhone(),
                        m.getRole()))
                .toList();
        Long assigned = dose.getSchedule() == null || dose.getSchedule().getAssignedUser() == null
                ? null : dose.getSchedule().getAssignedUser().getId();
        Long stepOneRecipient = step == 2 ? recipientOfStepOne(dose.getId()) : null;
        return RecipientPicker.pick(step, chain, assigned, stepOneRecipient);
    }

    private Long recipientOfStepOne(Long doseId) {
        List<Long> ids = jdbc.queryForList(
                "SELECT notified_user_id FROM escalations WHERE dose_id = ? AND step = 1", Long.class, doseId);
        return ids.isEmpty() ? null : ids.getFirst();
    }

    enum Outcome { SENT, NO_PHONE, NO_RECIPIENT, FAILED, CANCELLED, EXPIRED }

    /** @return false if this step was already recorded (a duplicate message) */
    private boolean record(Long doseId, int step, Long userId, Outcome outcome, Instant now) {
        Timestamp at = Timestamp.from(now);
        return jdbc.update("""
                INSERT INTO escalations (dose_id, step, notified_user_id, outcome, sent_at, cancelled_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (dose_id, step) DO NOTHING
                """, doseId, step, userId, outcome.name(),
                outcome == Outcome.SENT ? at : null,
                outcome == Outcome.CANCELLED ? at : null,
                at) == 1;
    }

    /**
     * A failed text is recorded and the chain continues, so the next person (and finally an
     * admin) is still contacted. Throwing instead would roll back and retry this step, and
     * could stall the whole chain on one bad phone number.
     */
    private boolean send(ChainMember to, String text) {
        try {
            notifier.sendSms(to.phone(), text);
            return true;
        } catch (Notifier.NotifierException e) {
            log.warn("Could not text {}: {}", to.name(), e.getMessage());
            return false;
        }
    }

    /** E.g. "CareCircle: Grandma Rose's 8:00 AM dose of Fictionalol (10 mg) hasn't been marked as given..." */
    static String alertText(ScheduledDose dose, CareCircle circle, int step) {
        String when = TIME.format(dose.getDueAt().atZone(circle.zone()));
        String what = circle.getRecipientName() + "'s " + when + " dose of " + dose.getMedication().getName()
                + " (" + dose.getMedication().getDosage() + ")";
        String lead = step == LAST_STEP ? "MISSED: " : "";
        return "CareCircle: " + lead + what + " hasn't been marked as given. "
                + "Please check and record it in the app. (Alert " + step + " of " + LAST_STEP + ")";
    }
}
