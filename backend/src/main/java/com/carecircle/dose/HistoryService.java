package com.carecircle.dose;

import com.carecircle.circle.CareCircle;
import com.carecircle.circle.CircleAccess;
import com.carecircle.circle.CirclePermission;
import com.carecircle.circle.EscalationTiming;
import com.carecircle.common.PersonRef;
import com.carecircle.common.error.ApiException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * The dose history: every dose that has come due, newest first, with optional filters and
 * one page at a time.
 *
 * <h2>Why hand-written SQL</h2>
 * Filters are optional, so the WHERE clause depends on which ones were given. The SQL is built
 * from fixed fragments ("AND m.id = :medicationId") and every value is a named parameter,
 * never pasted into the text, so user input can't change the query (no SQL injection).
 * The same WHERE feeds a COUNT(*) for the total number of pages.
 */
@Service
public class HistoryService {

    public static final int MAX_PAGE_SIZE = 100;

    /** Status filter: what happened to the dose. */
    public enum Outcome { GIVEN, SKIPPED, MISSED }

    public record HistoryQuery(LocalDate from, LocalDate to, Long medicationId, Long caregiverId, Outcome status,
                               int page, int size) {
    }

    /**
     * @param minutesLate for given doses: how long after the due time it was given (0 if early)
     */
    public record HistoryItem(Long doseId, Instant dueAt, LocalDate localDate, LocalTime localTime,
                              Long medicationId, String medicationName, String dosage, TimelineStatus status,
                              PersonRef administeredBy, Instant administeredAt, Long minutesLate, String skipReason) {
    }

    public record HistoryPage(LocalDate from, LocalDate to, List<HistoryItem> items, int page, int size,
                              long totalItems, int totalPages) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final CircleAccess access;
    private final Clock clock;

    public HistoryService(NamedParameterJdbcTemplate jdbc, CircleAccess access, Clock clock) {
        this.jdbc = jdbc;
        this.access = access;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public HistoryPage history(Long userId, Long circleId, HistoryQuery query) {
        CareCircle circle = access.require(userId, circleId, CirclePermission.VIEW_CIRCLE).getCircle();
        if (query.page() < 0 || query.size() < 1 || query.size() > MAX_PAGE_SIZE) {
            throw ApiException.badRequest("page must be 0 or more and size between 1 and " + MAX_PAGE_SIZE);
        }
        ZoneId zone = circle.zone();
        Instant now = clock.instant();
        EscalationTiming timing = circle.escalationTiming();
        DateRange range = DateRange.of(query.from(), query.to(), zone, now);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("circleId", circleId)
                .addValue("from", Timestamp.from(range.startInstant(zone)))
                .addValue("to", Timestamp.from(range.endInstantExclusive(zone)))
                .addValue("now", Timestamp.from(now))
                .addValue("missedBefore", Timestamp.from(now.minus(timing.missedAfter())));
        StringBuilder where = new StringBuilder("""
                WHERE m.circle_id = :circleId
                  AND d.due_at >= :from AND d.due_at < :to
                  AND (d.due_at <= :now OR d.status <> 'PENDING')
                """); // doses that came due, plus any given or skipped early; upcoming ones are on the timeline
        if (query.medicationId() != null) {
            where.append(" AND m.id = :medicationId");
            params.addValue("medicationId", query.medicationId());
        }
        if (query.caregiverId() != null) {
            where.append(" AND d.administered_by = :caregiverId");
            params.addValue("caregiverId", query.caregiverId());
        }
        if (query.status() != null) {
            where.append(switch (query.status()) {
                case GIVEN -> " AND d.status = 'GIVEN'";
                case SKIPPED -> " AND d.status = 'SKIPPED'";
                case MISSED -> " AND d.status = 'PENDING' AND d.due_at <= :missedBefore";
            });
        }
        String from = """
                FROM scheduled_doses d
                JOIN medications m ON m.id = d.medication_id
                LEFT JOIN users u ON u.id = d.administered_by
                """;

        long total = jdbc.queryForObject("SELECT count(*) " + from + where, params, Long.class);
        params.addValue("limit", query.size()).addValue("offset", (long) query.page() * query.size());
        List<HistoryItem> items = new ArrayList<>();
        jdbc.query("""
                SELECT d.id, d.due_at, d.status, d.administered_at, d.skip_reason,
                       m.id AS medication_id, m.name AS medication_name, m.dosage,
                       u.id AS by_id, u.name AS by_name
                """ + from + where + """
                 ORDER BY d.due_at DESC, d.id DESC
                LIMIT :limit OFFSET :offset
                """, params, rs -> {
            Instant dueAt = rs.getTimestamp("due_at").toInstant();
            Timestamp administered = rs.getTimestamp("administered_at");
            Instant administeredAt = administered == null ? null : administered.toInstant();
            DoseStatus stored = DoseStatus.valueOf(rs.getString("status"));
            Long minutesLate = stored == DoseStatus.GIVEN
                    ? Math.max(0, Duration.between(dueAt, administeredAt).toMinutes()) : null;
            items.add(new HistoryItem(rs.getLong("id"), dueAt, LocalDate.ofInstant(dueAt, zone),
                    LocalTime.ofInstant(dueAt, zone), rs.getLong("medication_id"), rs.getString("medication_name"),
                    rs.getString("dosage"), TimelineStatus.of(stored, dueAt, now, timing),
                    rs.getObject("by_id") == null ? null : new PersonRef(rs.getLong("by_id"), rs.getString("by_name")),
                    administeredAt, minutesLate, rs.getString("skip_reason")));
        });
        int totalPages = (int) ((total + query.size() - 1) / query.size()); // round up
        return new HistoryPage(range.from(), range.to(), items, query.page(), query.size(), total, totalPages);
    }
}
