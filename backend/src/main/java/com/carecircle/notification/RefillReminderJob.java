package com.carecircle.notification;

import com.carecircle.audit.AuditAction;
import com.carecircle.audit.AuditLog;
import com.carecircle.circle.Membership;
import com.carecircle.circle.MembershipRepository;
import com.carecircle.circle.Role;
import com.carecircle.medication.RefillService;
import com.carecircle.medication.RefillService.Forecast;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/**
 * Once a day, texts each circle's admins about medications that run out within 7 days.
 *
 * <p>Each (medication, run-out date) is reminded once: the refill_reminders table's primary key
 * is claimed before texting, so running the job again the same day sends nothing new. If the
 * pills are restocked and the date moves, the new date gets its own reminder when it's near.
 */
@Component
public class RefillReminderJob {

    private static final Logger log = LoggerFactory.getLogger(RefillReminderJob.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH);

    private final RefillService refills;
    private final MembershipRepository memberships;
    private final JdbcTemplate jdbc;
    private final Notifier notifier;
    private final AuditLog auditLog;
    private final Clock clock;

    RefillReminderJob(RefillService refills, MembershipRepository memberships, JdbcTemplate jdbc, Notifier notifier,
                      AuditLog auditLog, Clock clock) {
        this.refills = refills;
        this.memberships = memberships;
        this.jdbc = jdbc;
        this.notifier = notifier;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    @Scheduled(cron = "${carecircle.refills.reminder-cron}", zone = "UTC")
    @Transactional
    public int sendReminders() {
        int sent = 0;
        for (Forecast forecast : refills.needingRefill()) {
            if (claim(forecast)) {
                remindAdmins(forecast);
                sent++;
            }
        }
        log.info("Refill reminders sent for {} medications", sent);
        return sent;
    }

    /** @return true the first time this medication + run-out date is seen */
    private boolean claim(Forecast forecast) {
        return jdbc.update("""
                INSERT INTO refill_reminders (medication_id, runs_out_on, sent_at) VALUES (?, ?, ?)
                ON CONFLICT DO NOTHING
                """, forecast.medicationId(), Date.valueOf(forecast.runsOutOn()), Timestamp.from(clock.instant())) == 1;
    }

    private void remindAdmins(Forecast forecast) {
        String text = "CareCircle: " + forecast.recipientName() + "'s " + forecast.name() + " (" + forecast.dosage()
                + ") will run out around " + DATE.format(forecast.runsOutOn()) + ". Only "
                + forecast.pillsRemaining() + " pills left. Please arrange a refill.";
        for (Membership member : memberships.findEscalationChainWithUser(forecast.circleId())) {
            String phone = member.getUser().getPhone();
            if (member.getRole() == Role.ADMIN && phone != null) {
                try {
                    notifier.sendSms(phone, text);
                } catch (Notifier.NotifierException e) {
                    log.warn("Refill reminder to {} failed: {}", member.getUser().getName(), e.getMessage());
                }
            }
        }
        auditLog.record(forecast.circleId(), null, AuditAction.REFILL_REMINDER_SENT, Map.of(
                "medicationId", forecast.medicationId(),
                "runsOutOn", forecast.runsOutOn().toString(),
                "pillsRemaining", forecast.pillsRemaining()));
    }
}
