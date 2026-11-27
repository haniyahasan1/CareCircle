package com.carecircle.common.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transactional outbox: how a service says "publish this message" safely.
 *
 * <h2>The problem it solves</h2>
 * A service often needs to change the database AND publish a message. Doing both directly
 * can't be made atomic: commit then publish, and a crash in between loses the message;
 * publish then commit, and a rollback leaves a message about something that didn't happen.
 *
 * <h2>The fix</h2>
 * {@link #enqueue} only INSERTs the message into the outbox_messages table, inside the same
 * transaction as the change. Both commit, or neither does. {@link OutboxRelay} then publishes
 * the rows to RabbitMQ separately, retrying until RabbitMQ confirms.
 *
 * <p>The trade-off: a message can be published more than once (if the app crashes after
 * publishing but before marking the row as sent). Consumers must therefore be idempotent.
 */
@Component
public class Outbox {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public Outbox(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    /** @param routingKey where RabbitMQ should route it, e.g. "dose.due" */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(String routingKey, Object message) {
        try {
            jdbc.update("INSERT INTO outbox_messages (routing_key, payload) VALUES (?, ?::jsonb)",
                    routingKey, objectMapper.writeValueAsString(message));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Message can't be turned into JSON: " + message, e);
        }
    }
}
