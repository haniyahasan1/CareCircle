package com.carecircle;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks that Flyway created the V1 tables and that the database itself enforces
 * the rules we wrote into the schema (unique emails, valid roles).
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class FlywayMigrationIT {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void createsTheFirstTables() {
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class);

        assertThat(tables).contains("users", "care_circles", "memberships");
    }

    @Test
    void emailsAreUniqueIgnoringCase() {
        jdbc.update("INSERT INTO users (name, email, password_hash) VALUES ('Sara', 'sara@example.com', 'x')");

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO users (name, email, password_hash) VALUES ('Sara 2', 'SARA@example.com', 'x')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsUnknownRoles() {
        Long userId = jdbc.queryForObject(
                "INSERT INTO users (name, email, password_hash) VALUES ('Omar', 'omar@example.com', 'x') RETURNING id",
                Long.class);
        Long circleId = jdbc.queryForObject(
                "INSERT INTO care_circles (recipient_name, recipient_timezone, created_by) "
                        + "VALUES ('Grandma Rose', 'America/Toronto', ?) RETURNING id",
                Long.class, userId);

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO memberships (user_id, circle_id, role) VALUES (?, ?, 'SUPERUSER')",
                userId, circleId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
