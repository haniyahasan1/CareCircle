package com.carecircle.common.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;

/**
 * Publishes outbox rows to RabbitMQ, oldest first, every second.
 *
 * <ul>
 *   <li>{@code FOR UPDATE SKIP LOCKED}: if two copies of the app run this at once, each takes
 *       different rows instead of both publishing the same ones.</li>
 *   <li>Publisher confirms: we wait for RabbitMQ to say "stored" before marking a row as
 *       published. If RabbitMQ is down, the exception rolls back and the rows are retried on the
 *       next run.</li>
 * </ul>
 */
@Component
class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int BATCH_SIZE = 100;

    private record Row(long id, String routingKey, String payload) {
    }

    private final JdbcTemplate jdbc;
    private final RabbitTemplate rabbit;
    private final Clock clock;

    OutboxRelay(JdbcTemplate jdbc, RabbitTemplate rabbit, Clock clock) {
        this.jdbc = jdbc;
        this.rabbit = rabbit;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${carecircle.outbox.poll-interval-ms}")
    @Transactional
    public void publishPending() {
        List<Row> rows = jdbc.query("""
                SELECT id, routing_key, payload::text AS payload FROM outbox_messages
                WHERE published_at IS NULL
                ORDER BY id
                LIMIT ?
                FOR UPDATE SKIP LOCKED
                """, (rs, i) -> new Row(rs.getLong("id"), rs.getString("routing_key"), rs.getString("payload")),
                BATCH_SIZE);
        if (rows.isEmpty()) {
            return;
        }

        rabbit.invoke(channel -> {
            for (Row row : rows) {
                channel.send(MessagingConfig.EVENTS_EXCHANGE, row.routingKey(), toAmqp(row));
            }
            channel.waitForConfirmsOrDie(5_000); // throws if RabbitMQ didn't confirm every message
            return null;
        });

        Timestamp now = Timestamp.from(clock.instant());
        jdbc.batchUpdate("UPDATE outbox_messages SET published_at = ? WHERE id = ?",
                rows.stream().map(row -> new Object[] {now, row.id()}).toList());
        log.debug("Published {} outbox messages", rows.size());
    }

    private static Message toAmqp(Row row) {
        return MessageBuilder.withBody(row.payload().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .setMessageId("outbox-" + row.id()) // lets consumers spot duplicates if they need to
                .build();
    }
}
