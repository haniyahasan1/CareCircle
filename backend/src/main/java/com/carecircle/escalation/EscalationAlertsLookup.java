package com.carecircle.escalation;

import com.carecircle.common.PersonRef;
import com.carecircle.dose.DoseAlerts;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Provides the dose package's {@link DoseAlerts}: escalation rows, grouped by dose. */
@Component
class EscalationAlertsLookup implements DoseAlerts {

    private final NamedParameterJdbcTemplate jdbc;

    EscalationAlertsLookup(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<Long, List<Alert>> forDoses(Collection<Long> doseIds) {
        Map<Long, List<Alert>> byDose = new HashMap<>();
        if (doseIds.isEmpty()) {
            return byDose;
        }
        jdbc.query("""
                SELECT e.dose_id, e.step, e.outcome, e.created_at, u.id AS user_id, u.name
                FROM escalations e LEFT JOIN users u ON u.id = e.notified_user_id
                WHERE e.dose_id IN (:doseIds)
                ORDER BY e.dose_id, e.step
                """, Map.of("doseIds", doseIds), rs -> {
            PersonRef notified = rs.getObject("user_id") == null ? null
                    : new PersonRef(rs.getLong("user_id"), rs.getString("name"));
            byDose.computeIfAbsent(rs.getLong("dose_id"), id -> new ArrayList<>())
                    .add(new Alert(rs.getInt("step"), notified, rs.getString("outcome"),
                            rs.getTimestamp("created_at").toInstant()));
        });
        return byDose;
    }
}
