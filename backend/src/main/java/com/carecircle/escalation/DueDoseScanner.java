package com.carecircle.escalation;

import com.carecircle.common.outbox.Outbox;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;

/**
 * Notices doses that have just become due and starts their escalation chain.
 *
 * <p>In ONE transaction: marks each dose "escalation started" and writes a {@code dose.due}
 * message to the outbox. If anything fails, neither happens, and the next scan tries again.
 * {@code SKIP LOCKED} lets several app copies scan at once without picking the same dose.
 */
@Component
class DueDoseScanner {

    private static final int BATCH_SIZE = 200;

    private final JdbcTemplate jdbc;
    private final Outbox outbox;
    private final EscalationProperties properties;
    private final Clock clock;

    DueDoseScanner(JdbcTemplate jdbc, Outbox outbox, EscalationProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${carecircle.escalation.scan-interval-ms}")
    @Transactional
    public int startEscalations() {
        Instant now = clock.instant();
        var started = jdbc.query("""
                UPDATE scheduled_doses SET escalation_started_at = ?
                WHERE id IN (
                    SELECT id FROM scheduled_doses
                    WHERE status = 'PENDING' AND escalation_started_at IS NULL
                      AND due_at <= ? AND due_at > ?
                    ORDER BY due_at
                    LIMIT ?
                    FOR UPDATE SKIP LOCKED)
                RETURNING id, due_at
                """,
                (rs, i) -> new EscalationMessages.DoseDue(rs.getLong("id"), rs.getTimestamp("due_at").toInstant()),
                Timestamp.from(now), Timestamp.from(now), Timestamp.from(now.minus(properties.startWindow())),
                BATCH_SIZE);
        started.forEach(doseDue -> outbox.enqueue(EscalationQueues.DOSE_DUE_KEY, doseDue));
        return started.size();
    }
}
