package com.carecircle.escalation;

import com.carecircle.common.outbox.MessagingConfig;
import com.carecircle.escalation.EscalationMessages.DoseDue;
import com.carecircle.escalation.EscalationMessages.EscalationStep;
import com.carecircle.escalation.EscalationService.StepResult;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Receives escalation messages from RabbitMQ.
 *
 * <p>A message is acknowledged (removed from the queue) only when the method returns normally.
 * If it throws, Spring retries it a few times, then sends it to the dead-letter queue
 * (see application.yml). So a crash mid-way means redelivery, never a lost step; that's why
 * EscalationService ignores duplicates.
 */
@Component
class EscalationListener {

    private final EscalationService escalations;
    private final RabbitTemplate rabbit;
    private final EscalationProperties properties;
    private final Clock clock;

    EscalationListener(EscalationService escalations, RabbitTemplate rabbit, EscalationProperties properties,
                       Clock clock) {
        this.escalations = escalations;
        this.rabbit = rabbit;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * A dose just became due: start its chain with step 1. Step 1 isn't due for another 15
     * minutes, so the step worker will park it in the wait queue.
     *
     * <p>No outbox here: this method changes nothing in the database, so "publish, then
     * acknowledge" is enough. A crash in between just means step 1 is published twice,
     * which the step worker ignores.
     */
    @RabbitListener(queues = EscalationQueues.DOSE_DUE_QUEUE)
    void onDoseDue(DoseDue message) {
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, EscalationQueues.STEP_KEY,
                new EscalationStep(message.doseId(), 1));
    }

    @RabbitListener(queues = EscalationQueues.STEPS_QUEUE)
    void onStep(EscalationStep message) {
        if (escalations.runStep(message.doseId(), message.step()) instanceof StepResult.WaitUntil wait) {
            park(message, wait.time());
        }
    }

    /**
     * Puts the message in the wait queue with an expiration: RabbitMQ moves it back to the steps
     * queue when it expires. Waits at most one hop, then the worker checks the clock again.
     */
    private void park(EscalationStep message, Instant until) {
        Duration remaining = Duration.between(clock.instant(), until);
        long waitMs = Math.max(1, Math.min(remaining.toMillis(), properties.maxWaitHop().toMillis()));
        // The default exchange ("") routes straight to the queue with the same name.
        rabbit.convertAndSend("", EscalationQueues.WAIT_QUEUE, message, amqp -> {
            amqp.getMessageProperties().setExpiration(String.valueOf(waitMs));
            return amqp;
        });
    }
}
