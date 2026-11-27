package com.carecircle.audit;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Records actions in the audit log. Services call it as the last step of a change:
 * <pre>
 * auditLog.record(circleId, userId, AuditAction.DOSE_GIVEN, Map.of("doseId", 42));
 * </pre>
 *
 * <p>{@code Propagation.MANDATORY}: it must be called inside the caller's transaction, and fails
 * loudly otherwise. The audit row and the change it describes then commit together or not at
 * all, so the log never claims something happened that was rolled back (or misses something
 * that wasn't).
 *
 * <p>This package depends on nothing else in the app, so every feature can use it.
 */
@Component
public class AuditLog {

    private final AuditEventRepository events;
    private final Clock clock;

    public AuditLog(AuditEventRepository events, Clock clock) {
        this.events = events;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long circleId, Long actorId, AuditAction action, Map<String, ?> details) {
        events.save(new AuditEvent(circleId, actorId, action, new LinkedHashMap<>(details), clock.instant()));
    }
}
