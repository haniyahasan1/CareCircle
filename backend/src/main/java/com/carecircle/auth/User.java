package com.carecircle.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A person who can log in: an adult child, a home care worker, a neighbour.
 *
 * <p>{@code @Entity} tells JPA (Hibernate) to map this class to the {@code users} table.
 * Field names map to snake_case columns automatically (passwordHash -> password_hash).
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY) // the database assigns the id on insert
    private Long id;

    @Column(nullable = false)
    private String name;

    /** Always stored lower-cased; see {@link #normalizeEmail(String)}. */
    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String passwordHash;

    private String phone;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** JPA needs a no-argument constructor to create objects when loading rows. */
    protected User() {
    }

    public User(String name, String email, String passwordHash, String phone, Instant createdAt) {
        this.name = name;
        this.email = normalizeEmail(email);
        this.passwordHash = passwordHash;
        this.phone = phone;
        this.createdAt = createdAt;
    }

    /** "  Sara@Example.com " and "sara@example.com" are the same account. */
    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase();
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getPhone() {
        return phone;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
