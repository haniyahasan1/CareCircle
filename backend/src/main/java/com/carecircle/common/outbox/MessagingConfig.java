package com.carecircle.common.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The RabbitMQ pieces shared by every feature. Spring declares these on the broker at startup
 * (and leaves them alone if they already exist).
 *
 * <pre>
 *   carecircle.events (topic exchange) --routing key--> feature queues (e.g. escalation.steps)
 *   carecircle.dead   (fanout exchange) ------------->  carecircle.dead-letters
 * </pre>
 * A message that keeps failing (after retries) is "dead-lettered" into carecircle.dead-letters
 * instead of being retried forever or silently dropped. Someone can inspect it there.
 */
@Configuration
public class MessagingConfig {

    public static final String EVENTS_EXCHANGE = "carecircle.events";
    public static final String DEAD_LETTER_EXCHANGE = "carecircle.dead";
    public static final String DEAD_LETTER_QUEUE = "carecircle.dead-letters";

    @Bean
    TopicExchange eventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE);
    }

    @Bean
    FanoutExchange deadLetterExchange() {
        return new FanoutExchange(DEAD_LETTER_EXCHANGE);
    }

    @Bean
    Queue deadLetterQueue() {
        return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
    }

    @Bean
    Binding deadLetterBinding() {
        return BindingBuilder.bind(deadLetterQueue()).to(deadLetterExchange());
    }

    /** Message bodies are JSON, written and read with the app's ObjectMapper (handles Instant etc.). */
    @Bean
    MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }
}
