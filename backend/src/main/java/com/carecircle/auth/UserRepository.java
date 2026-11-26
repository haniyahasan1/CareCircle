package com.carecircle.auth;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Database access for users. Spring Data JPA writes the implementation for us at startup:
 * {@link JpaRepository} gives save/findById/delete..., and methods named like
 * {@code findByEmail} are turned into SQL ({@code WHERE email = ?}) from their name.
 *
 * <p>Callers must pass an already-normalized (lower-cased) email.
 */
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String normalizedEmail);

    boolean existsByEmail(String normalizedEmail);
}
