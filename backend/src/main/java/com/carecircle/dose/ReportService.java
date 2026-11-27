package com.carecircle.dose;

import com.carecircle.circle.CareCircle;
import com.carecircle.circle.CircleAccess;
import com.carecircle.circle.CirclePermission;
import com.carecircle.circle.EscalationTiming;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * The printable adherence report: per medication, how many doses were given on time, given
 * late, skipped and missed over a date range.
 *
 * <p>One SQL query does all the counting: GROUP BY medication, and COUNT(*) FILTER (WHERE ...)
 * for each kind of outcome, so the database reads each dose row once.
 * "On time" means given before the first alert (the circle's "late" threshold).
 */
@Service
public class ReportService {

    /**
     * @param pending          due recently and not handled yet (not counted for adherence)
     * @param adherencePercent given / (all - pending), rounded; null if nothing to count
     */
    public record ReportRow(Long medicationId, String name, String dosage, long scheduled, long givenOnTime,
                            long givenLate, long skipped, long missed, long pending, Integer adherencePercent) {

        static ReportRow of(Long medicationId, String name, String dosage, long scheduled, long onTime, long late,
                            long skipped, long missed, long pending) {
            long counted = scheduled - pending;
            Integer adherence = counted == 0 ? null : (int) Math.round(100.0 * (onTime + late) / counted);
            return new ReportRow(medicationId, name, dosage, scheduled, onTime, late, skipped, missed, pending,
                    adherence);
        }
    }

    public record Report(String recipientName, String timezone, LocalDate from, LocalDate to, Instant generatedAt,
                         int lateAfterMinutes, List<ReportRow> medications, ReportRow totals) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final CircleAccess access;
    private final Clock clock;

    public ReportService(NamedParameterJdbcTemplate jdbc, CircleAccess access, Clock clock) {
        this.jdbc = jdbc;
        this.access = access;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Report report(Long userId, Long circleId, LocalDate from, LocalDate to) {
        CareCircle circle = access.require(userId, circleId, CirclePermission.VIEW_CIRCLE).getCircle();
        ZoneId zone = circle.zone();
        Instant now = clock.instant();
        EscalationTiming timing = circle.escalationTiming();
        DateRange range = DateRange.of(from, to, zone, now);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("circleId", circleId)
                .addValue("from", Timestamp.from(range.startInstant(zone)))
                .addValue("to", Timestamp.from(range.endInstantExclusive(zone)))
                .addValue("now", Timestamp.from(now))
                .addValue("lateAfterMinutes", timing.firstAlertMinutes())
                .addValue("missedBefore", Timestamp.from(now.minus(timing.missedAfter())));

        List<ReportRow> rows = jdbc.query("""
                SELECT m.id, m.name, m.dosage,
                       count(*) AS scheduled,
                       count(*) FILTER (WHERE d.status = 'GIVEN'
                           AND d.administered_at <= d.due_at + make_interval(mins => :lateAfterMinutes)) AS on_time,
                       count(*) FILTER (WHERE d.status = 'GIVEN'
                           AND d.administered_at > d.due_at + make_interval(mins => :lateAfterMinutes)) AS late,
                       count(*) FILTER (WHERE d.status = 'SKIPPED') AS skipped,
                       count(*) FILTER (WHERE d.status = 'PENDING' AND d.due_at <= :missedBefore) AS missed,
                       count(*) FILTER (WHERE d.status = 'PENDING' AND d.due_at > :missedBefore) AS pending
                FROM scheduled_doses d
                JOIN medications m ON m.id = d.medication_id
                WHERE m.circle_id = :circleId
                  AND d.due_at >= :from AND d.due_at < :to
                  AND (d.due_at <= :now OR d.status <> 'PENDING') -- a dose given early counts too
                GROUP BY m.id, m.name, m.dosage
                ORDER BY lower(m.name)
                """, params, (rs, i) -> ReportRow.of(rs.getLong("id"), rs.getString("name"), rs.getString("dosage"),
                rs.getLong("scheduled"), rs.getLong("on_time"), rs.getLong("late"), rs.getLong("skipped"),
                rs.getLong("missed"), rs.getLong("pending")));

        ReportRow totals = ReportRow.of(null, "All medications", null,
                rows.stream().mapToLong(ReportRow::scheduled).sum(),
                rows.stream().mapToLong(ReportRow::givenOnTime).sum(),
                rows.stream().mapToLong(ReportRow::givenLate).sum(),
                rows.stream().mapToLong(ReportRow::skipped).sum(),
                rows.stream().mapToLong(ReportRow::missed).sum(),
                rows.stream().mapToLong(ReportRow::pending).sum());
        return new Report(circle.getRecipientName(), zone.getId(), range.from(), range.to(), now,
                timing.firstAlertMinutes(), rows, totals);
    }
}
