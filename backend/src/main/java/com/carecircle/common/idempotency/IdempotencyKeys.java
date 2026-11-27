package com.carecircle.common.idempotency;

import com.carecircle.common.error.ApiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

/**
 * Makes a request safe to retry. The client sends a random {@code Idempotency-Key} header;
 * if the same user sends the same key again, they get the first request's result back
 * instead of the action running a second time.
 *
 * <h2>How it works (all inside the caller's transaction)</h2>
 * <ol>
 *   <li>{@link #claim}: {@code INSERT} the key. The primary key (user, key) makes this act as a
 *       lock: if a duplicate request arrives while the first is still running, its INSERT
 *       waits for the first transaction to finish.</li>
 *   <li>If the INSERT inserted nothing, the key was used before: return the saved response.</li>
 *   <li>Otherwise the caller does the work, then calls {@link #complete} to save its response.</li>
 * </ol>
 * The key, the work and the saved response commit together. If the work fails and rolls back,
 * the key disappears too, so a retry runs the request again rather than replaying an error.
 */
@Component
public class IdempotencyKeys {

    /** Keys are remembered for a day: plenty for retries, and the table stays small. */
    static final Duration RETENTION = Duration.ofHours(24);

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public IdempotencyKeys(JdbcTemplate jdbc, ObjectMapper objectMapper, Clock clock) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * @param request a short description of what the key is for, e.g. "administer dose 42".
     *                Reusing a key for a different request is a client bug and gets 422.
     * @return the earlier response if this key was already used, or empty if this is the first
     *         time (and the caller should go ahead)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> Optional<T> claim(Long userId, String key, String request, Class<T> responseType) {
        validate(key);
        int inserted = jdbc.update("""
                INSERT INTO idempotency_keys (user_id, idempotency_key, request, created_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id, idempotency_key) DO NOTHING
                """, userId, key, request, Timestamp.from(clock.instant()));
        if (inserted == 1) {
            return Optional.empty();
        }

        var previous = jdbc.queryForMap(
                "SELECT request, response_body FROM idempotency_keys WHERE user_id = ? AND idempotency_key = ?",
                userId, key);
        if (!request.equals(previous.get("request"))) {
            throw ApiException.unprocessable("This Idempotency-Key was already used for a different request");
        }
        return Optional.of(read((String) previous.get("response_body"), responseType));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void complete(Long userId, String key, Object response) {
        jdbc.update("UPDATE idempotency_keys SET response_body = ? WHERE user_id = ? AND idempotency_key = ?",
                write(response), userId, key);
    }

    /** Deletes keys older than a day. Called by a daily job. */
    @Transactional
    public int deleteExpired() {
        return jdbc.update("DELETE FROM idempotency_keys WHERE created_at < ?",
                Timestamp.from(clock.instant().minus(RETENTION)));
    }

    private static void validate(String key) {
        if (key.isBlank() || key.length() > 100) {
            throw ApiException.badRequest("Idempotency-Key must be 1 to 100 characters");
        }
    }

    private String write(Object response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store response for idempotency key", e);
        }
    }

    private <T> T read(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read stored response for idempotency key", e);
        }
    }
}
