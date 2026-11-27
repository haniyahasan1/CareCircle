package com.carecircle.dose;

import com.carecircle.common.PersonRef;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * The missed-dose alerts sent for doses, so the timeline can show "Text sent to Omar at 8:15".
 *
 * <p>Dependency inversion: the dose package defines what it needs, and the escalation package
 * provides it (EscalationAlertsLookup). The escalation package already depends on this one,
 * so dose never imports escalation and the two can't form a cycle.
 */
public interface DoseAlerts {

    /**
     * @param outcome SENT, NO_PHONE, NO_RECIPIENT, FAILED, CANCELLED or EXPIRED
     * @param at      when the step ran
     */
    record Alert(int step, PersonRef notified, String outcome, Instant at) {
    }

    /** Alerts for these doses in one query, keyed by dose id (doses without alerts are absent). */
    Map<Long, List<Alert>> forDoses(Collection<Long> doseIds);
}
