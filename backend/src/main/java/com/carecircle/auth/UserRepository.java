package com.carecircle.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

/**
 * Database access for users. Spring Data JPA writes the implementation for us at startup:
 * {@link JpaRepository} gives save/findById/delete...
 *
 * <p>Callers must pass an already-normalized (lower-cased) email.
 *
 * <p><b>Why {@code lower(u.email)}:</b> the unique index in V1 is on {@code lower(email)}.
 * Postgres only uses an expression index when the query contains the same expression, so a
 * plain {@code WHERE email = ?} would scan every row of the users table on every login
 * (O(n) in the number of users). Matching the indexed expression makes it an index lookup
 * (O(log n)).
 */
public interface UserRepository extends JpaRepository<User, Long> {

    @Query("select u from User u where lower(u.email) = :normalizedEmail")
    Optional<User> findByEmail(String normalizedEmail);

    @Query("select count(u) > 0 from User u where lower(u.email) = :normalizedEmail")
    boolean existsByEmail(String normalizedEmail);
}
