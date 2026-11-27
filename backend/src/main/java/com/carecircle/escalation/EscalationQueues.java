package com.carecircle.escalation;

import com.carecircle.common.outbox.MessagingConfig;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The RabbitMQ queues for escalation.
 *
 * <pre>
 *   carecircle.events --"dose.due"--------> escalation.dose-due --> EscalationListener.onDoseDue
 *   carecircle.events --"escalation.step"--> escalation.steps    --> EscalationListener.onStep
 *
 *   escalation.wait (a "delay queue": nobody consumes it)
 *     each message has an expiration (TTL). When it expires, RabbitMQ "dead-letters" it to
 *     carecircle.events with routing key "escalation.step", which lands it back in
 *     escalation.steps. That's a delayed message using only standard RabbitMQ features.
 * </pre>
 *
 * <p>Why the wait is capped (see EscalationProperties.maxWaitHop): RabbitMQ only expires the
 * message at the <em>front</em> of a queue. A 60-minute message in front would hold back a
 * 1-minute one behind it. With every wait at most one hop long, nothing is held back by more
 * than one hop, and the worker re-checks the app's clock on each arrival.
 */
@Configuration
class EscalationQueues {

    static final String DOSE_DUE_KEY = "dose.due";
    static final String STEP_KEY = "escalation.step";

    static final String DOSE_DUE_QUEUE = "escalation.dose-due";
    static final String STEPS_QUEUE = "escalation.steps";
    static final String WAIT_QUEUE = "escalation.wait";

    @Bean
    Queue doseDueQueue() {
        return workQueue(DOSE_DUE_QUEUE);
    }

    @Bean
    Queue stepsQueue() {
        return workQueue(STEPS_QUEUE);
    }

    @Bean
    Queue waitQueue() {
        return QueueBuilder.durable(WAIT_QUEUE)
                .deadLetterExchange(MessagingConfig.EVENTS_EXCHANGE)
                .deadLetterRoutingKey(STEP_KEY)
                .build();
    }

    @Bean
    Binding doseDueBinding(TopicExchange eventsExchange) {
        return BindingBuilder.bind(doseDueQueue()).to(eventsExchange).with(DOSE_DUE_KEY);
    }

    @Bean
    Binding stepsBinding(TopicExchange eventsExchange) {
        return BindingBuilder.bind(stepsQueue()).to(eventsExchange).with(STEP_KEY);
    }

    /** Durable (survives a RabbitMQ restart); failing messages go to the dead-letter queue. */
    private static Queue workQueue(String name) {
        return QueueBuilder.durable(name).deadLetterExchange(MessagingConfig.DEAD_LETTER_EXCHANGE).build();
    }
}
