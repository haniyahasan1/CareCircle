package com.carecircle.escalation;

import java.time.Instant;

/** The messages that travel through RabbitMQ for the escalation chain (as JSON). */
final class EscalationMessages {

    private EscalationMessages() {
    }

    /** "This dose just became due": the event published (through the outbox) by DueDoseScanner. */
    record DoseDue(Long doseId, Instant dueAt) {
    }

    /**
     * "Run escalation step N for this dose." Deliberately holds no time: the worker computes
     * when the step is due from the database, so a change to the circle's timing applies even
     * to alerts already waiting.
     */
    record EscalationStep(Long doseId, int step) {
    }
}
