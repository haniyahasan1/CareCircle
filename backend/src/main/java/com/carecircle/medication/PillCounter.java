package com.carecircle.medication;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Takes pills off a medication's count when a dose is given.
 *
 * <p>Why one SQL statement instead of {@code medication.setPillsRemaining(count - 1)}?
 * Reading the count into Java, subtracting and writing it back is "read-modify-write": if two
 * <em>different</em> doses of the same medication are logged at the same moment, both read 30,
 * both write 29, and a dose is lost from the count. {@code SET x = x - n} is done by Postgres
 * on the locked row, so concurrent updates queue up and every one is counted.
 *
 * <p>The count never goes below zero (GREATEST). A wrong count shouldn't stop anyone from
 * recording that a dose was given; refill reminders (milestone 7) will prompt a recount.
 */
@Component
public class PillCounter {

    private final JdbcTemplate jdbc;

    public PillCounter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return the number of pills left after this dose */
    @Transactional(propagation = Propagation.MANDATORY)
    public int takeOneDose(Long medicationId) {
        return jdbc.queryForObject("""
                UPDATE medications
                SET pills_remaining = GREATEST(pills_remaining - pills_per_dose, 0)
                WHERE id = ?
                RETURNING pills_remaining
                """, Integer.class, medicationId);
    }
}
